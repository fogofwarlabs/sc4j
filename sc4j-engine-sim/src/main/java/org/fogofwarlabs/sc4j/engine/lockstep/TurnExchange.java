package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the turn exchange of one turn step of a lockstep session over its transport: tops the local turns in transit up to a count, receives
 * the next turn of every participant once all of them arrived, and tops the turns in transit up again. A step whose receive misses a turn is
 * retried as a whole. {@link #sendMissingTurns(int)} tops the turns up without receiving.
 * <p>
 * The count of turns in transit is the latency in turn steps: a command the source took in a step runs that many steps later on every machine.
 * <p>
 * <b>Saved turns.</b> {@link #saveTurns} saves the turns in transit between two steps, and their restore goes back to them. Every participant must
 * save and go back between the same steps. The next step after that first receives every turn that the participants sent before and does not return
 * these turns; until all of them arrived, the step misses a turn. The following steps return the saved turns in transit, then the turns that were
 * sent after going back.
 */
public final class TurnExchange {
    /**
     * Holds the turns of one receive once they arrived.
     */
    private static final class Batch {
        private @Nullable List<@NotNull PeerTurn> turns;

        private Batch() {
            this.turns = null;
        }
    }

    /**
     * Holds the turns in transit between two steps.
     */
    private final class SavedTurns implements StatePart.SavedValues {
        private final @NotNull List<@NotNull Batch> batches;
        private final @NotNull List<byte @NotNull []> surplusTurns;

        private final int commonCount;
        private final int departureCount;

        private final int maximumTurnsInTransit;

        private SavedTurns(@NotNull List<@NotNull Batch> batches, int maximumTurnsInTransit) {
            this.batches      = batches;
            this.surplusTurns = List.copyOf(TurnExchange.this.surplusTurns);

            this.commonCount    = TurnExchange.this.commonCount;
            this.departureCount = TurnExchange.this.departureCount;

            this.maximumTurnsInTransit = maximumTurnsInTransit;
        }

        /**
         * Checks whether the values can be restored.
         *
         * @throws IllegalStateException if a participant departed since, or more turns than the maximum are in transit
         */
        @Override
        public void checkRestore() {
            if (this.departureCount != TurnExchange.this.departureCount) {
                throw Exceptions.newIllegalStateException("A participant left the game after the state was saved.");
            }

            if (TurnExchange.this.countMissingTurns(this.maximumTurnsInTransit) < 0) {
                throw Exceptions.newIllegalStateException("More than {0} turns are in transit.", this.maximumTurnsInTransit);
            }
        }

        /**
         * Restores the values.
         * <p>
         * Withholds the turns in transit from the following steps and sets the saved ones.
         */
        @Override
        public void restore() {
            TurnExchange exchange = TurnExchange.this;

            exchange.withholdTurns(this.maximumTurnsInTransit);

            exchange.savedBatches.clear();
            exchange.savedBatches.addAll(this.batches);

            exchange.surplusTurns.clear();
            exchange.surplusTurns.addAll(this.surplusTurns);

            exchange.commonCount = this.commonCount;
        }
    }


    private final @NotNull LockstepTransport transport;
    private final @NotNull TurnSource source;

    /**
     * The number of receives of the transport that returned turns.
     */
    private int receivedCount;
    /**
     * The receives from this count on are returned by steps; the turns of the earlier ones were sent before going back to saved turns.
     */
    private int resumedCount;
    /**
     * The number of receives the participants have in common: that of the last step, or {@link #resumedCount} after going back.
     */
    private int commonReceivedCount;
    /**
     * The number of turns in transit that every participant has sent. A participant may have sent more ({@link #surplusTurns}).
     */
    private int commonCount;

    private final @NotNull ArrayDeque<@NotNull Batch> savedBatches;
    private final @NotNull ArrayDeque<@NotNull Batch> awaitedBatches;
    private final @NotNull ArrayDeque<byte @NotNull []> surplusTurns;

    private final @NotNull List<@NotNull PeerDeparture> departures;
    private final @NotNull List<@NotNull PeerTurn> departedTurns;
    private int departureCount;

    /**
     * Creates a {@link TurnExchange} instance.
     *
     * @param transport the transport of the session
     * @param source    the local participant's outgoing turns
     */
    public TurnExchange(@NotNull LockstepTransport transport, @NotNull TurnSource source) {
        this.transport = transport;
        this.source    = source;

        this.receivedCount       = 0;
        this.resumedCount        = 0;
        this.commonReceivedCount = 0;
        this.commonCount         = 0;

        this.savedBatches   = new ArrayDeque<>();
        this.awaitedBatches = new ArrayDeque<>();
        this.surplusTurns   = new ArrayDeque<>();

        this.departures     = new ArrayList<>();
        this.departedTurns  = new ArrayList<>();
        this.departureCount = 0;
    }

    /**
     * @return the transport of the session
     */
    public @NotNull LockstepTransport getTransport() {
        return this.transport;
    }

    /**
     * @return the local turns that later steps return: the saved ones and those in transit
     */
    public int getTurnsInTransit() {
        int sent = this.isResuming() ? this.surplusTurns.size() : this.transport.getTurnsInTransit();

        return this.savedBatches.size() + sent;
    }

    /**
     * Tests whether turns that were sent before going back to saved turns did not arrive yet.
     */
    private boolean isResuming() {
        return this.receivedCount < this.resumedCount;
    }


    /**
     * Runs the exchange of one turn step.
     *
     * @param turnsInTransit the local turns kept in transit; with {@code 0} the step sends nothing and only receives
     * @return the participants' turns of the step in execution order, or {@code null} while a participant's turn is missing
     */
    public @Nullable List<@NotNull PeerTurn> exchange(int turnsInTransit) {
        if (!this.receiveEarlierTurns()) {
            return null;
        }

        this.sendTurns(turnsInTransit);

        Batch saved = this.savedBatches.pollFirst();
        List<PeerTurn> turns = saved != null ? saved.turns : this.receiveTurns();

        if (turns == null) {
            return null;
        }

        this.commonReceivedCount = this.receivedCount;

        this.raiseCommonCount(turnsInTransit);

        this.commonCount = Math.max(this.commonCount - 1, 0);

        this.raiseCommonCount(turnsInTransit);
        this.sendTurns(turnsInTransit);

        if (!this.departedTurns.isEmpty()) {
            List<PeerTurn> joined = new ArrayList<>(this.departedTurns);

            joined.addAll(turns);
            this.departedTurns.clear();

            return joined;
        }

        return turns;
    }

    /**
     * Tops the local turns in transit up to a count without receiving, sending a turn of the outgoing source for each missing one. Every
     * participant must call it between the same steps with the same count.
     *
     * @param turnsInTransit the local turns kept in transit
     * @return the number of turns sent, {@code 0} if the count was in transit already
     * @throws IllegalStateException if turns that were sent before going back to saved turns did not arrive yet
     */
    public int sendMissingTurns(int turnsInTransit) {
        if (this.isResuming()) {
            throw Exceptions.newIllegalStateException("The turns that were sent before going back did not arrive yet.");
        }

        int sent = this.sendTurns(turnsInTransit);

        this.raiseCommonCount(turnsInTransit);

        return sent;
    }

    /**
     * Sends a turn of the local participant in addition to those of the steps.
     *
     * @param turn the turn bytes, copied
     */
    public void sendTurn(byte @NotNull [] turn) {
        if (this.getTurnsInTransit() >= this.commonCount) {
            this.surplusTurns.addLast(turn.clone());
        }

        if (!this.isResuming()) {
            this.transport.sendTurn(turn);
        }
    }

    /**
     * Takes the departures reported by the receives since the previous call ({@link LockstepTransport#takeDepartures()}).
     *
     * @return the departures in the order of the receives
     */
    public @NotNull List<@NotNull PeerDeparture> takeDepartures() {
        List<PeerDeparture> taken = this.transport.takeDepartures();

        if (!this.departures.isEmpty()) {
            List<PeerDeparture> joined = new ArrayList<>(this.departures);

            joined.addAll(taken);
            this.departures.clear();

            taken = joined;
        }

        this.departureCount += taken.size();

        return taken;
    }

    /**
     * Saves the turns in transit between two steps. They cannot be restored after a participant departed. The restore can take turns from the
     * source, which no participant runs, so the values of the source are restored after it.
     *
     * @param maximumTurnsInTransit the largest number of turns any participant has in transit, the same for every participant
     * @return the saved turns
     */
    public StatePart.@NotNull SavedValues saveTurns(int maximumTurnsInTransit) {
        List<Batch> batches = new ArrayList<>(this.savedBatches);
        int awaited = this.commonCount - batches.size();

        while (this.awaitedBatches.size() < awaited) {
            this.awaitedBatches.addLast(new Batch());
        }

        for (Batch batch : this.awaitedBatches) {
            if (batches.size() == this.commonCount) {
                break;
            }

            batches.add(batch);
        }

        return new SavedTurns(batches, maximumTurnsInTransit);
    }

    /**
     * Counts the turns the local participant sends before every participant has the maximum number in transit.
     */
    private int countMissingTurns(int maximumTurnsInTransit) {
        return this.commonReceivedCount + maximumTurnsInTransit - this.receivedCount - this.transport.getTurnsInTransit();
    }

    /**
     * Withholds every turn in transit from the following steps. Sends turns until the local participant has the maximum number in transit, so
     * that every participant withholds the same number.
     */
    private void withholdTurns(int maximumTurnsInTransit) {
        int resumed = this.commonReceivedCount + maximumTurnsInTransit;
        int missing = this.countMissingTurns(maximumTurnsInTransit);

        for (int index = 0; index < missing; index++) {
            this.transport.sendTurn(this.source.takeTurn());
        }

        this.resumedCount        = resumed;
        this.commonReceivedCount = resumed;
    }

    /**
     * Receives the turns that were sent before going back to saved turns, then sends the saved surplus turns.
     *
     * @return {@code true} if none of them is missing, {@code false} otherwise
     */
    private boolean receiveEarlierTurns() {
        if (!this.isResuming()) {
            return true;
        }

        while (this.isResuming()) {
            Batch batch = this.awaitedBatches.peekFirst();
            List<PeerTurn> turns = this.receiveTurns();

            if (turns == null) {
                return false;
            }

            List<PeerDeparture> taken = this.transport.takeDepartures();

            this.departures.addAll(taken);

            if (batch == null || !this.savedBatches.contains(batch)) {
                this.keepDepartedTurns(turns, taken);
            }
        }

        for (byte[] turn : this.surplusTurns) {
            this.transport.sendTurn(turn);
        }

        return true;
    }

    /**
     * Keeps the turns of departed participants for the next step.
     */
    private void keepDepartedTurns(@NotNull List<@NotNull PeerTurn> turns, @NotNull List<@NotNull PeerDeparture> taken) {
        for (PeerDeparture departure : taken) {
            for (PeerTurn turn : turns) {
                if (turn.getPeer() == departure.getPeer()) {
                    this.departedTurns.add(new PeerTurn(turn.getPeer(), turn.getTurn().clone()));
                }
            }
        }
    }

    /**
     * Receives the next turns of the transport and copies them if a saved state awaits them.
     */
    private @Nullable List<@NotNull PeerTurn> receiveTurns() {
        List<PeerTurn> turns = this.transport.receiveTurns();

        if (turns == null) {
            return null;
        }

        Batch batch = this.awaitedBatches.pollFirst();

        this.receivedCount++;

        if (batch != null) {
            List<PeerTurn> copied = new ArrayList<>(turns.size());

            for (int index = 0; index < turns.size(); index++) {
                PeerTurn turn = turns.get(index);

                copied.add(new PeerTurn(turn.getPeer(), turn.getTurn().clone()));
            }

            batch.turns = copied;
        }

        return turns;
    }

    private int sendTurns(int turnsInTransit) {
        int sent = 0;

        while (this.getTurnsInTransit() < turnsInTransit) {
            this.sendTurn(this.source.takeTurn());

            sent++;
        }

        return sent;
    }

    /**
     * Raises the number of turns in transit that every participant has sent to a count. The oldest surplus turns are among them then.
     */
    private void raiseCommonCount(int count) {
        while (this.commonCount < count) {
            this.surplusTurns.pollFirst();

            this.commonCount++;
        }
    }
}

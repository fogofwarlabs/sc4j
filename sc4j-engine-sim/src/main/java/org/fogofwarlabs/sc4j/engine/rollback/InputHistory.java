package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurnWriter;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.fogofwarlabs.sc4j.engine.session.DepartureLog;
import org.fogofwarlabs.sc4j.engine.session.Participant;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Keeps the inputs of the ticks a rollback session can still run again, in a ring of reused {@link TickInputSlot}s: every participant's input
 * of each tick, decoded once into the slot's reusable input. It fills a tick's missing inputs before the tick runs (the local participant's sent
 * input, a departed participant's empty one, a prediction of every other), replaces predictions with the inputs that arrived and with the
 * confirmed ones, and reports the first tick that ran with a wrong prediction; it never touches the timeline itself.
 */
final class InputHistory {
    /**
     * The value of a tick that names none, above every tick.
     */
    static final int NO_TICK = Integer.MAX_VALUE;

    private static final @NotNull Logger LOGGER = Logger.of(InputHistory.class);

    private final @NotNull SessionRoster roster;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
    private final @NotNull InputPrediction prediction;

    private @NotNull TickInputSlot @NotNull [] slots;

    private final @NotNull CommandTurn @NotNull [] latestInputs;
    private final int @NotNull [] latestTicks;
    private final @Nullable CommandTurnWriter @NotNull [] predictionWriters;

    private final int @NotNull [] correctedTicks;
    private int confirmed;

    private int mispredictionCount;

    /**
     * Creates an {@link InputHistory} instance before the first tick.
     *
     * @param roster     the participants of the session
     * @param commands   the command types of the game by id, which decode the inputs
     * @param prediction the prediction of the missing remote inputs
     * @param capacity   the ticks the ring holds, at least the ticks a rollback runs again and the ticks about to run and to be recorded
     */
    InputHistory(@NotNull SessionRoster roster, @NotNull CommandRegistry<? extends CommandType<?>> commands, @NotNull InputPrediction prediction,
                 int capacity) {
        int count = roster.getCount();

        this.roster     = roster;
        this.commands   = commands;
        this.prediction = prediction;

        this.slots = new TickInputSlot[capacity];

        this.latestInputs      = new CommandTurn[count];
        this.latestTicks       = new int[count];
        this.predictionWriters = new CommandTurnWriter[count];

        this.correctedTicks = new int[count];
        this.confirmed      = 0;

        this.mispredictionCount = 0;

        for (int index = 0; index < capacity; index++) {
            this.slots[index] = new TickInputSlot(roster);
        }

        for (int index = 0; index < count; index++) {
            Participant participant = roster.getParticipant(index);

            this.latestInputs[index]      = new CommandTurn(participant.getPeer(), participant.getPlayer());
            this.predictionWriters[index] = participant.isObserver() ? null : new CommandTurnWriter(participant.getPlayer());
        }

        Arrays.fill(this.latestTicks, -1);
    }

    /**
     * @return the ticks whose inputs are all confirmed
     */
    int getConfirmedTick() {
        return this.confirmed;
    }

    /**
     * @return the remote inputs so far that arrived different from their prediction
     */
    int getMispredictionCount() {
        return this.mispredictionCount;
    }


    /**
     * Grows the ring so that it holds at least a number of ticks; the slots keep their ticks and inputs. A smaller capacity changes nothing.
     *
     * @param capacity the ticks the ring holds, at least the ticks a rollback runs again and the ticks about to run and to be recorded
     */
    void ensureCapacity(int capacity) {
        TickInputSlot[] current = this.slots;

        if (capacity <= current.length) {
            return;
        }

        TickInputSlot[] grown = new TickInputSlot[capacity];
        List<TickInputSlot> unused = new ArrayList<>();

        for (TickInputSlot slot : current) {
            if (slot.getTick() < 0) {
                unused.add(slot);
            } else {
                grown[slot.getTick() % capacity] = slot;
            }
        }

        for (int index = 0; index < capacity; index++) {
            if (grown[index] == null) {
                grown[index] = unused.isEmpty() ? new TickInputSlot(this.roster) : unused.removeLast();
            }
        }

        this.slots = grown;
    }

    /**
     * Returns the slot of a tick the history holds.
     *
     * @param tick the tick
     * @return the slot
     * @throws IllegalStateException if the history holds no inputs of the tick
     */
    @NotNull TickInputSlot getSlot(int tick) {
        TickInputSlot slot = this.slots[tick % this.slots.length];

        if (slot.getTick() != tick) {
            throw Exceptions.newIllegalStateException("The rollback session holds no inputs of tick {0}.", tick);
        }

        return slot;
    }

    /**
     * Returns the slot of a tick that ran or is about to run; the slot of a new tick is cleared, once the tick it held before is recorded.
     *
     * @param tick        the tick
     * @param runningTick the tick the timeline runs next
     * @param finalized   the ticks recorded so far
     * @return the slot
     * @throws IllegalStateException if the history holds no inputs of the tick and cannot start it
     */
    @NotNull TickInputSlot requireSlot(int tick, int runningTick, int finalized) {
        TickInputSlot slot = this.slots[tick % this.slots.length];

        if (slot.getTick() == tick) {
            return slot;
        }

        if (tick != runningTick || slot.getTick() >= finalized) {
            throw Exceptions.newIllegalStateException("The rollback session holds no inputs of tick {0}.", tick);
        }

        slot.reset(tick);

        return slot;
    }

    /**
     * Fills the missing inputs of a tick before it runs: the local participant's sent input, an empty input of a departed participant or an
     * observer, and the prediction of every other remote participant.
     *
     * @param slot       the slot of the tick
     * @param stamper    the sender of the local inputs
     * @param departures the departures of the session
     * @throws UncheckedIOException if a predicted input does not fit the engine format
     */
    void fill(@NotNull TickInputSlot slot, @NotNull LocalInputStamper stamper, @NotNull DepartureLog departures) {
        int tick = slot.getTick();
        int localIndex = this.roster.getLocalIndex();

        for (int index = 0; index < this.roster.getCount(); index++) {
            if (slot.isFilled(index) && !slot.isPredicted(index)) {
                continue;
            }

            CommandTurn input = slot.getInput(index);

            if (index == localIndex) {
                input.copyFrom(stamper.getSentInput(tick));
                slot.fill(index, false, false);

                continue;
            }

            CommandTurnWriter writer = this.predictionWriters[index];

            if (writer == null || departures.hasDeparted(index)) {
                input.clear();
            } else {
                CommandTurn latest = this.latestTicks[index] >= 0 ? this.latestInputs[index] : null;

                this.prediction.predict(this.roster.getParticipant(index), tick, latest, writer);
                this.readPrediction(input, writer);
            }

            slot.fill(index, true, false);
        }
    }

    /**
     * Takes the next confirmed tick from the participants' turns the transport received for it: replaces the inputs the tick ran with by the
     * confirmed ones (a participant without turn gives an empty input) and decodes each received turn into the tick's slot.
     *
     * @param turns       the received turns of the tick in execution order
     * @param stamper     the sender of the local inputs
     * @param runningTick the tick the timeline runs next
     * @param finalized   the ticks recorded so far
     * @return {@code true} if the tick ran with another input than a confirmed one, {@code false} otherwise
     * @throws UncheckedIOException if a received turn is not an input of the engine format with commands of the game
     */
    boolean confirm(@NotNull List<@NotNull PeerTurn> turns, @NotNull LocalInputStamper stamper, int runningTick, int finalized) {
        int tick = this.confirmed;
        TickInputSlot slot = this.requireSlot(tick, runningTick, finalized);
        boolean ran = tick < runningTick;
        boolean wrong = false;
        int turnIndex = 0;
        int localIndex = this.roster.getLocalIndex();

        for (int index = 0; index < this.roster.getCount(); index++) {
            LockstepPeer peer = this.roster.getParticipant(index).getPeer();
            CommandTurn input = slot.getInput(index);
            boolean arrived = turnIndex < turns.size() && turns.get(turnIndex).getPeer() == peer;
            boolean same;

            if (arrived) {
                byte[] bytes = turns.get(turnIndex++).getTurn();

                if (index == localIndex) {
                    same = true;

                    if (!slot.isFilled(index)) {
                        input.copyFrom(stamper.getSentInput(tick));
                    }
                } else {
                    same = slot.isFilled(index) && input.hasSameCommands(bytes);

                    this.decode(input, bytes, index, tick);
                }
            } else {
                same = slot.isFilled(index) && input.getCommandCount() == 0;

                input.clear();
            }

            slot.fill(index, false, arrived && index != localIndex);

            if (ran && !same) {
                this.countMisprediction(peer, tick);
                wrong = true;
            }
        }

        this.confirmed++;

        return wrong;
    }

    /**
     * Replaces the predicted inputs of the ticks that ran with the remote inputs that arrived since, before their ticks are confirmed.
     *
     * @param transport   the transport, which holds the inputs that arrived
     * @param departures  the departures of the session
     * @param present     the present tick of the timeline
     * @param runningTick the tick the timeline runs next
     * @return the first tick that ran with a wrong prediction, or {@link #NO_TICK}
     * @throws UncheckedIOException if an arrived input is not an input of the engine format with commands of the game
     */
    int correct(@NotNull TickInputTransport transport, @NotNull DepartureLog departures, int present, int runningTick) {
        int firstWrong = NO_TICK;

        for (int index = 0; index < this.roster.getCount(); index++) {
            LockstepPeer peer = this.roster.getParticipant(index).getPeer();

            if (index == this.roster.getLocalIndex() || departures.hasDeparted(index)) {
                continue;
            }

            int end = Math.min(transport.getHeldTurns(peer), present);
            int tick = Math.max(this.correctedTicks[index], this.confirmed);

            for (; tick < end; tick++) {
                TickInputSlot slot = this.getSlot(tick);

                if (!slot.isPredicted(index)) {
                    continue;
                }

                byte[] bytes = transport.peekTurn(peer, tick);

                if (bytes == null) {
                    break;
                }

                CommandTurn input = slot.getInput(index);
                boolean same = input.hasSameCommands(bytes);

                this.decode(input, bytes, index, tick);
                slot.fill(index, false, false);

                if (tick < runningTick && !same) {
                    this.countMisprediction(peer, tick);
                    firstWrong = Math.min(firstWrong, tick);
                }
            }

            this.correctedTicks[index] = Math.max(this.correctedTicks[index], tick);
        }

        return firstWrong;
    }

    private void countMisprediction(@NotNull LockstepPeer peer, int tick) {
        this.mispredictionCount++;
        LOGGER.debug("ROLLBACK: the input of {0} for tick {1} differs from its prediction.", peer, tick);
    }

    /**
     * Decodes an arrived input of a participant into a slot's input and keeps it as the participant's latest one if its tick is the latest.
     */
    private void decode(@NotNull CommandTurn input, byte @NotNull [] bytes, int index, int tick) {
        try {
            input.read(bytes, this.commands);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception, "The input of {0} for tick {1} is refused before it runs: {2}",
                                                     input.getPeer(), tick, exception.getMessage());
        }

        if (tick > this.latestTicks[index]) {
            this.latestInputs[index].copyFrom(input);
            this.latestTicks[index] = tick;
        }
    }

    /**
     * Makes an input hold the commands a prediction submitted to its writer: an empty input without decoding when it submitted none.
     */
    private void readPrediction(@NotNull CommandTurn input, @NotNull CommandTurnWriter writer) {
        if (writer.getQueuedCount() == 0) {
            input.clear();

            return;
        }

        try {
            input.read(writer.takeTurn(), this.commands);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }
}

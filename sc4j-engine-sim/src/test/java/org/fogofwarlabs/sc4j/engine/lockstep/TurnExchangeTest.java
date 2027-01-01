package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Tests that the participants of a {@link TurnExchange} go back to saved turns with turn counts that change and differ between them.
 */
final class TurnExchangeTest {
    private static final int RUNS = 200;
    private static final int STEPS = 60;

    private static final int PEERS = 3;
    private static final int MAXIMUM_TURNS = 8;
    private static final int MAXIMUM_LATENCY = 4;

    /**
     * Sends numbered turns and keeps the turns of each step.
     */
    private static final class Participant {
        private final @NotNull LockstepPeer peer;
        private final @NotNull TurnExchange exchange;

        private final @NotNull List<@NotNull List<@NotNull Integer>> steps;
        private final @NotNull List<@NotNull Integer> sent;
        private int lastNumber;

        private Participant(@NotNull InMemoryLockstepNetwork network, @NotNull LockstepPeer peer) {
            this.peer     = peer;
            this.exchange = new TurnExchange(network.getTransport(peer), this::takeTurn);

            this.steps      = new ArrayList<>();
            this.sent       = new ArrayList<>();
            this.lastNumber = 0;
        }

        private byte @NotNull [] takeTurn() {
            this.lastNumber++;
            this.sent.add(this.lastNumber);

            return ByteBuffer.allocate(Integer.BYTES).putInt(this.lastNumber).array();
        }

        /**
         * Sends a turn before the other participants send theirs.
         */
        private void sendEarly() {
            if (this.exchange.getTurnsInTransit() < MAXIMUM_TURNS) {
                this.exchange.sendTurn(this.takeTurn());
            }
        }

        private boolean step(int latency) {
            List<PeerTurn> turns = this.exchange.exchange(latency);

            if (turns == null) {
                return false;
            }

            this.steps.add(turns.stream().map(turn -> ByteBuffer.wrap(turn.getTurn()).getInt()).toList());

            return true;
        }
    }

    /**
     * Holds the turns that every participant saved after the same step.
     */
    private static final class SavedStep {
        private final @NotNull List<StatePart.@NotNull SavedValues> turns;
        private final @NotNull List<@NotNull List<@NotNull List<@NotNull Integer>>> steps;
        /**
         * The turns in transit of each participant, which the steps after a restore return again.
         */
        private final @NotNull List<@NotNull List<@NotNull Integer>> inTransit;

        private SavedStep(@NotNull List<@NotNull Participant> participants) {
            this.turns     = new ArrayList<>();
            this.steps     = new ArrayList<>();
            this.inTransit = new ArrayList<>();

            for (Participant participant : participants) {
                int count = participant.exchange.getTurnsInTransit();

                this.turns.add(participant.exchange.saveTurns(MAXIMUM_TURNS));
                this.steps.add(List.copyOf(participant.steps));
                this.inTransit.add(List.copyOf(participant.sent.subList(participant.sent.size() - count, participant.sent.size())));
            }
        }

        private void restore(@NotNull List<@NotNull Participant> participants, int index) {
            Participant participant = participants.get(index);

            this.turns.get(index).checkRestore();
            this.turns.get(index).restore();

            participant.steps.clear();
            participant.steps.addAll(this.steps.get(index));
            participant.sent.clear();

            // The turns in transit are the last ones sent for a state that is saved before the next step.
            participant.sent.addAll(this.inTransit.get(index));
        }
    }

    @Test
    void every_participant_returns_the_same_turns_after_going_back() {
        for (int run = 0; run < RUNS; run++) {
            this.runSteps(new Random(run), run);
        }
    }

    @Test
    void missing_turns_are_refused_until_the_turns_sent_before_going_back_arrived() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        List<Participant> participants = List.of(new Participant(network, first), new Participant(network, second));
        SavedStep saved = new SavedStep(participants);

        saved.restore(participants, 0);

        Participant participant = participants.getFirst();

        Assertions.assertThrows(IllegalStateException.class, () -> participant.exchange.sendMissingTurns(1));

        saved.restore(participants, 1);

        Assertions.assertFalse(participants.getLast().step(0));
        Assertions.assertFalse(participant.step(0));
        Assertions.assertEquals(1, participant.exchange.sendMissingTurns(1));
    }

    private void runSteps(@NotNull Random random, int run) {
        List<LockstepPeer> peers = new ArrayList<>();

        for (int index = 0; index < PEERS; index++) {
            peers.add(new LockstepPeer(index));
        }

        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
        List<Participant> participants = peers.stream().map(peer -> new Participant(network, peer)).toList();
        int latency = 1 + random.nextInt(MAXIMUM_LATENCY);
        List<SavedStep> saved = new ArrayList<>(List.of(new SavedStep(participants)));

        for (int step = 0; step < STEPS; step++) {
            if (random.nextInt(6) == 0) {
                saved.add(new SavedStep(participants));
            }

            if (random.nextInt(8) == 0) {
                latency = 1 + random.nextInt(MAXIMUM_LATENCY);
            }

            if (random.nextInt(4) == 0) {
                participants.get(random.nextInt(PEERS)).sendEarly();
            }

            SavedStep restored = random.nextInt(6) == 0 ? saved.get(random.nextInt(saved.size())) : null;

            this.runStep(random, participants, latency, restored);

            for (int index = 0; index < PEERS; index++) {
                Assertions.assertEquals(participants.getFirst().steps, participants.get(index).steps, "run " + run + " step " + step);
            }

            if (restored != null) {
                this.runInTransit(participants, latency, restored, "run " + run + " step " + step);
            }
        }
    }

    /**
     * Runs the next step of every participant, each after attempts of the others; each goes back to a saved step first if one is supplied.
     */
    private void runStep(@NotNull Random random, @NotNull List<@NotNull Participant> participants, int latency, @Nullable SavedStep restored) {
        boolean[] done = new boolean[PEERS];
        boolean[] back = new boolean[PEERS];
        int left = PEERS;

        while (left > 0) {
            int index = random.nextInt(PEERS);

            if (done[index]) {
                continue;
            }

            if (restored != null && !back[index]) {
                restored.restore(participants, index);

                back[index] = true;

                continue;
            }

            if (participants.get(index).step(latency)) {
                done[index] = true;
                left--;
            }
        }
    }

    /**
     * Runs steps until every turn that was in transit at the saved step was returned and compares them.
     */
    private void runInTransit(@NotNull List<@NotNull Participant> participants, int latency, @NotNull SavedStep restored, @NotNull String message) {
        int first = restored.steps.getFirst().size();
        int longest = restored.inTransit.stream().mapToInt(List::size).max().orElse(0);

        while (participants.getFirst().steps.size() < first + longest) {
            this.runStep(new Random(longest), participants, latency, null);
        }

        for (Participant participant : participants) {
            int peer = participant.peer.getNumber();
            List<Integer> expected = restored.inTransit.get(peer);
            List<Integer> returned = participant.steps.stream().skip(first).limit(expected.size()).map(step -> step.get(peer)).toList();

            Assertions.assertEquals(expected, returned, message);
        }
    }
}

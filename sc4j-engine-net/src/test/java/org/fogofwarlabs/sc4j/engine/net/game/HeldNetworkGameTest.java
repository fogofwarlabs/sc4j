package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackGameScenario;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Tests network games of two machines whose {@link SimulationControl} holds and advances them, each with a turn-based and a rollback session.
 */
final class HeldNetworkGameTest {
    private static final int TICK_MILLIS = 20;
    private static final long FRAME_MILLIS = 5L;
    private static final int FRAME_LIMIT = 100_000;

    private static final int TICKS = 40;
    private static final int SETTLING_FRAMES = 100;
    private static final long HOLD_MILLIS = 180_000L;
    private static final long TIME_LIMIT_MILLIS = 1000L;
    private static final long OVERDUE_MILLIS = 30_000L;

    /**
     * One machine: its network game, shown on a stage with a control, and the calls of the stage's listeners.
     */
    private static final class Client {
        private final @NotNull NetworkGame<NetworkAddress> game;
        private final @NotNull GameStage stage;
        private final @NotNull SimulationControl control;

        private final @NotNull List<@NotNull PeerDeparture> departures;
        private final @NotNull List<@NotNull Integer> desyncCounts;

        private long time;

        private Client(@NotNull NetworkGame<NetworkAddress> game, long hostTime) {
            this.game    = game;
            this.stage   = new GameStage();
            this.control = new SimulationControl(this.stage);

            this.departures   = new ArrayList<>();
            this.desyncCounts = new ArrayList<>();

            this.stage.addListener(new GameStageListener() {
                @Override
                public void onDesynced(@NotNull SyncMismatch mismatch, int tick, int desyncCount) {
                    Client.this.desyncCounts.add(desyncCount);
                }

                @Override
                public void onDeparted(@NotNull PeerDeparture departure, int tick) {
                    Client.this.departures.add(departure);
                }
            });

            this.stage.show(this.getSession(), Objects.requireNonNull(game.findPacer()));

            this.time = this.control.getTime(hostTime);
        }

        private @NotNull GameSession getSession() {
            return Objects.requireNonNull(this.game.findSession());
        }

        private @NotNull NetworkSession getNetworkSession() {
            return Objects.requireNonNull(this.game.findNetworkSession());
        }

        private int getTick() {
            return this.stage.getTick();
        }

        private @NotNull List<@NotNull LockstepPeer> getOverduePeers() {
            return Objects.requireNonNull(this.getNetworkSession().findWaitingState()).getOverduePeers();
        }


        private long computeStateHash() {
            return this.getSession().getSimulation().computeTickHash();
        }

        private @NotNull SimulationAdvance advance(int ticks) {
            return this.advance(new SimulationAdvance.Builder(ticks).build());
        }

        private @NotNull SimulationAdvance advance(@NotNull SimulationAdvance advance) {
            this.control.advance(advance);

            return advance;
        }

        private void runFrame(long hostTime) {
            long previous = this.time;

            this.time = this.control.beginFrame(hostTime);

            this.stage.beginUpdate();
            this.game.runDueTicks(this.time - previous);
            this.stage.endUpdate();
            this.control.endUpdate();
            this.control.endFrame();
        }
    }

    /**
     * Holds the clients of a host and a guest and runs their frames in turns.
     */
    private static final class Machines implements AutoCloseable {
        private final @NotNull ManualNetworkClock clock;
        private final @NotNull Client host;
        private final @NotNull Client guest;

        private Machines(@NotNull SessionRules rules) throws IOException {
            this.clock = new ManualNetworkClock();

            List<NetworkGame<NetworkAddress>> games = new NetworkGameScenario().createNetworkGames(2, rules, this.clock);

            for (NetworkGame<NetworkAddress> game : games) {
                game.poll();

                Objects.requireNonNull(game.findGame()).getClock().setTickRate(TickRate.ofMillis(TICK_MILLIS));
            }

            this.host  = new Client(games.getFirst(), this.clock.getMillis());
            this.guest = new Client(games.getLast(), this.clock.getMillis());
        }

        private void runFrame() {
            this.clock.advance(FRAME_MILLIS);

            this.host.runFrame(this.clock.getMillis());
            this.guest.runFrame(this.clock.getMillis());
        }

        private void runFrames(long frames) {
            for (long frame = 0L; frame < frames; frame++) {
                this.runFrame();
            }
        }

        private void runUntil(@NotNull BooleanSupplier condition) {
            int frames = 0;

            while (!condition.getAsBoolean()) {
                this.runFrame();

                Assertions.assertTrue(++frames < FRAME_LIMIT, "the condition is still false after the frame limit");
            }
        }

        /**
         * Asserts that both games are held at a tick with equal states.
         */
        private void assertHeldAt(int tick) {
            for (Client client : List.of(this.host, this.guest)) {
                Assertions.assertEquals(SimulationControl.State.HELD, client.control.getState());
                Assertions.assertEquals(tick, client.getTick());
                Assertions.assertEquals(List.of(), client.desyncCounts);
            }

            Assertions.assertEquals(this.host.computeStateHash(), this.guest.computeStateHash());
        }

        /**
         * Closes the games of both machines.
         */
        @Override
        public void close() {
            this.guest.game.close();
            this.host.game.close();
        }
    }

    private static @NotNull List<@NotNull SessionRules> createRules() {
        return List.of(SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS)),
                       RollbackGameScenario.RULES);
    }

    @Test
    void both_machines_stop_at_the_same_tick_with_the_same_state_when_one_waits_for_the_other() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                Client host = machines.host;
                Client guest = machines.guest;

                machines.runFrames(SETTLING_FRAMES);
                machines.assertHeldAt(0);

                SimulationAdvance hostAdvance = host.advance(TICKS);

                machines.runFrames(SETTLING_FRAMES);

                int waitingTick = host.getTick();
                long waitingTime = host.time;

                Assertions.assertTrue(waitingTick < TICKS, rules.getInputExchange() + ": the host waits at tick " + waitingTick);

                machines.runFrames(SETTLING_FRAMES);

                Assertions.assertNull(hostAdvance.findStop());
                Assertions.assertEquals(waitingTick, host.getTick());
                Assertions.assertEquals(waitingTime, host.time, "the client time does not change during the wait");
                Assertions.assertEquals(0, guest.getTick());

                SimulationAdvance guestAdvance = guest.advance(TICKS);

                machines.runUntil(() -> hostAdvance.isDone() && guestAdvance.isDone());
                machines.runFrames(SETTLING_FRAMES);

                Assertions.assertEquals(SimulationAdvance.Stop.TICKS, hostAdvance.findStop());
                Assertions.assertEquals(SimulationAdvance.Stop.TICKS, guestAdvance.findStop());
                machines.assertHeldAt(TICKS);
            }
        }
    }

    @Test
    void the_time_limit_ends_the_wait_and_a_later_advance_continues() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                SimulationAdvance limited = machines.host.advance(new SimulationAdvance.Builder(TICKS).setTimeLimit(TIME_LIMIT_MILLIS).build());

                machines.runUntil(limited::isDone);

                Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, limited.findStop());
                Assertions.assertTrue(limited.getTicksRun() < TICKS);
                Assertions.assertEquals(limited.getTicksRun(), machines.host.getTick());

                SimulationAdvance guestAdvance = machines.guest.advance(TICKS);
                SimulationAdvance rest = machines.host.advance(TICKS - limited.getTicksRun());

                machines.runUntil(() -> guestAdvance.isDone() && rest.isDone());
                machines.runFrames(SETTLING_FRAMES);
                machines.assertHeldAt(TICKS);
            }
        }
    }

    @Test
    void a_long_hold_keeps_the_connection() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                SimulationAdvance hostAdvance = machines.host.advance(TICKS);

                machines.runFrames(HOLD_MILLIS / FRAME_MILLIS);

                Assertions.assertNull(hostAdvance.findStop());

                SimulationAdvance guestAdvance = machines.guest.advance(TICKS);

                machines.runUntil(() -> hostAdvance.isDone() && guestAdvance.isDone());
                machines.runFrames(SETTLING_FRAMES);
                machines.assertHeldAt(TICKS);

                Assertions.assertEquals(List.of(), machines.host.departures);
                Assertions.assertEquals(List.of(), machines.guest.departures);
            }
        }
    }

    @Test
    void a_participant_is_overdue_only_while_an_advance_waits_for_it() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                SimulationAdvance limited = new SimulationAdvance.Builder(TICKS).setTimeLimit(OVERDUE_MILLIS).build();

                machines.runFrames(OVERDUE_MILLIS / FRAME_MILLIS);

                Assertions.assertEquals(List.of(), machines.host.getOverduePeers(), rules.getInputExchange() + ": both machines are held");
                Assertions.assertEquals(List.of(), machines.guest.getOverduePeers(), rules.getInputExchange() + ": both machines are held");

                machines.host.advance(limited);
                machines.runUntil(() -> !machines.host.getOverduePeers().isEmpty());

                Assertions.assertNull(limited.findStop());

                machines.runUntil(limited::isDone);
                machines.runFrame();

                Assertions.assertEquals(List.of(), machines.host.getOverduePeers(), rules.getInputExchange() + ": the advance stopped");

                machines.runFrames(OVERDUE_MILLIS / FRAME_MILLIS);
                machines.host.advance(TICKS);
                machines.runFrame();

                Assertions.assertEquals(List.of(), machines.host.getOverduePeers(), rules.getInputExchange() + ": the wait started again");
            }
        }
    }

    @Test
    void a_resumed_machine_waits_for_the_held_one() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                machines.guest.control.resume();
                machines.runFrames(SETTLING_FRAMES);

                Assertions.assertTrue(machines.guest.getTick() < TICKS);

                SimulationAdvance hostAdvance = machines.host.advance(TICKS);

                machines.runUntil(hostAdvance::isDone);
                machines.runUntil(() -> machines.guest.getTick() >= TICKS);

                Assertions.assertEquals(TICKS, machines.host.getTick());
                Assertions.assertEquals(SimulationControl.State.RUNNING, machines.guest.control.getState());
            }
        }
    }

    @Test
    void every_desync_is_reported() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                new LockstepGameScenario().alterScout(machines.guest.getSession().getGame());

                SimulationAdvance hostAdvance = machines.host.advance(TICKS);
                SimulationAdvance guestAdvance = machines.guest.advance(TICKS);

                machines.runUntil(() -> hostAdvance.isDone() && guestAdvance.isDone());

                for (Client client : List.of(machines.host, machines.guest)) {
                    int count = client.game.getEvents().getDesyncCount();
                    List<Integer> counts = new ArrayList<>();

                    for (int index = 1; index <= count; index++) {
                        counts.add(index);
                    }

                    Assertions.assertTrue(count > 1, rules.getInputExchange() + ": " + count);
                    Assertions.assertEquals(counts, client.desyncCounts);
                }
            }
        }
    }

    @Test
    void a_departure_is_reported_once_to_the_other_machine_and_ends_the_wait() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                SimulationAdvance hostAdvance = machines.host.advance(TICKS);

                machines.runFrames(SETTLING_FRAMES);

                Assertions.assertNull(hostAdvance.findStop());

                machines.guest.game.leave(DepartureReason.of(TICKS));
                machines.runUntil(hostAdvance::isDone);

                Assertions.assertEquals(SimulationAdvance.Stop.TICKS, hostAdvance.findStop());
                Assertions.assertEquals(1, machines.host.departures.size());

                PeerDeparture departure = machines.host.departures.getFirst();

                Assertions.assertEquals(DepartureKind.LEFT, departure.getKind());
                Assertions.assertEquals(TICKS, departure.getReason().getCode());
                Assertions.assertSame(machines.host.getNetworkSession().getRoster().getPeers().getLast(), departure.getPeer());

                machines.guest.stage.leave();

                SimulationEnd end = Objects.requireNonNull(machines.guest.stage.findEnd());

                Assertions.assertEquals(SimulationEnd.LEFT_REASON, end.getReason());
                Assertions.assertEquals(List.of(), machines.guest.departures, "the own departure is not reported");
            }
        }
    }

    @Test
    void a_dropped_machine_is_reported_to_the_other_machine_and_ends_its_own_game() throws IOException {
        for (SessionRules rules : createRules()) {
            try (Machines machines = new Machines(rules)) {
                SimulationAdvance hostAdvance = machines.host.advance(TICKS);

                machines.runFrames(OVERDUE_MILLIS / FRAME_MILLIS);
                machines.host.getNetworkSession().dropWaitingPeers();
                machines.runUntil(hostAdvance::isDone);

                Assertions.assertEquals(List.of(DepartureKind.DROPPED), machines.host.departures.stream().map(PeerDeparture::getKind).toList());

                SimulationAdvance guestAdvance = machines.guest.advance(TICKS);

                machines.runUntil(guestAdvance::isDone);

                Assertions.assertEquals(SimulationAdvance.Stop.ENDED, guestAdvance.findStop());
                Assertions.assertEquals(List.of(), machines.guest.departures, "the own departure is not reported");
                Assertions.assertEquals(SimulationEnd.DROPPED_REASON, Objects.requireNonNull(machines.guest.stage.findEnd()).getReason());
                Assertions.assertNull(machines.host.stage.findEnd());

                machines.guest.stage.leave();

                Assertions.assertEquals(SimulationControl.State.ENDED, machines.guest.control.getState());
            }
        }
    }
}

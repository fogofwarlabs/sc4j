package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Tests that a {@link GameStage} without a control reports the shown games, their ticks and their ends and does not change their pace.
 */
final class GameStageTest {
    private static final int TICK_MILLIS = 10;
    private static final int TICKS = 3;

    /**
     * Records the calls of a stage.
     */
    private static final class StageLog implements GameStageListener {
        private final @NotNull List<@NotNull String> calls;

        private StageLog() {
            this.calls = new ArrayList<>();
        }

        @Override
        public void onShown(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            this.calls.add("shown");
        }

        @Override
        public void onSessionChanged(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            this.calls.add("changed");
        }

        @Override
        public void onTick(int tick) {
            this.calls.add("tick " + tick);
        }

        @Override
        public void onDesynced(@NotNull SyncMismatch mismatch, int tick, int desyncCount) {
            this.calls.add("desynced " + tick + " " + desyncCount);
        }

        @Override
        public void onDeparted(@NotNull PeerDeparture departure, int tick) {
            this.calls.add("departed " + departure.getPeer().getNumber() + " " + tick);
        }

        @Override
        public void onEnded(@NotNull SimulationEnd end) {
            this.calls.add("ended " + end.getReason());
        }

        @Override
        public void onLeft() {
            this.calls.add("left");
        }
    }

    /**
     * Reports the departures that the test adds.
     */
    private static final class DepartureStatus implements SessionStatus {
        private final @NotNull SessionRoster roster;
        private final @NotNull List<@NotNull PeerDeparture> departures;

        private DepartureStatus(@NotNull SessionRoster roster) {
            this.roster     = roster;
            this.departures = new ArrayList<>();
        }

        @Override
        public @NotNull SessionRoster getRoster() {
            return this.roster;
        }

        @Override
        public @NotNull List<@NotNull PeerDeparture> getDepartures() {
            return this.departures;
        }

        @Override
        public @Nullable WaitingState findWaitingState() {
            return null;
        }

        @Override
        public @NotNull SessionStatistics getStatistics() {
            return Assertions.fail("The stage reads no statistics.");
        }

        @Override
        public boolean isSettled() {
            return true;
        }

        @Override
        public void dropWaitingPeers() {
        }

        @Override
        public void leave(@NotNull DepartureReason reason) {
        }
    }

    private static @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(new GameDefinition.Builder().build(), setup);
    }

    private static @NotNull CommandRegistry<CommandType<?>> createCommands() {
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        return commands;
    }

    private static @NotNull GameSession createLocal() {
        Game game = createGame();

        return SessionFactory.createLocal(new DirectWorkService().getRoot(), game, createCommands(), game.getPlayer(0));
    }

    private static @NotNull SimulationPacer createPacer() {
        return new SimulationPacer(TickRate.ofMillis(TICK_MILLIS));
    }

    private final @NotNull GameStage stage;
    private final @NotNull StageLog log;

    GameStageTest() {
        this.stage = new GameStage();
        this.log   = new StageLog();

        this.stage.addListener(this.log);
    }

    private void updateStage() {
        this.stage.beginUpdate();
        this.stage.endUpdate();
    }

    @Test
    void a_shown_game_runs_at_the_pace_of_its_pacer_also_after_its_end() {
        GameSession session = createLocal();
        SimulationPacer pacer = createPacer();

        this.stage.show(session, pacer);
        this.stage.beginUpdate();

        Assertions.assertFalse(pacer.isHeld());
        Assertions.assertEquals(TICKS, pacer.update(TICKS * TICK_MILLIS, session::runTick));

        session.getGame().getOutcome().decide(session.getGame().getPlayer(0), PlayerOutcome.VICTORY);

        this.stage.endUpdate();

        Assertions.assertEquals(List.of("shown", "tick 1", "tick 2", "tick 3", "ended outcome"), this.log.calls);

        this.stage.beginUpdate();

        Assertions.assertEquals(1, pacer.update(TICK_MILLIS, session::runTick), "an ended game runs until it is left");

        this.stage.endUpdate();
        this.stage.leave();
        this.stage.leave();

        Assertions.assertEquals(List.of("shown", "tick 1", "tick 2", "tick 3", "ended outcome", "tick 4", "left"), this.log.calls);
        Assertions.assertEquals(TICKS + 1, this.stage.getTick());
        Assertions.assertNull(this.stage.findSession());
    }

    @Test
    void show_should_leave_another_game_and_report_only_changes_of_the_same_game() throws IOException {
        ReplayStart.Factory starts = () -> new ReplayStart(new Simulation(createGame()), TickInputs.NONE, ReplayEnd.atTick(TICKS));
        ReplayPlayer player = new ReplayPlayer(starts, ReplayPlayer.PauseMode.NO_TICKS, TICKS);
        GameSession replay = SessionFactory.createReplay(new DirectWorkService().getRoot(), player, createCommands());
        GameSession next = SessionFactory.createReplay(new DirectWorkService().getRoot(), player, createCommands());

        this.stage.show(createLocal(), createPacer());
        this.stage.show(replay, player.getPacer());

        Assertions.assertEquals(List.of("shown", "ended left", "left", "shown"), this.log.calls);

        this.log.calls.clear();
        this.stage.show(replay, player.getPacer());

        Assertions.assertEquals(List.of(), this.log.calls, "nothing changed");

        this.stage.show(next, player.getPacer());

        Assertions.assertEquals(List.of("changed"), this.log.calls);
        Assertions.assertSame(next, this.stage.findSession());
    }

    @Test
    void the_desyncs_and_the_departures_of_other_participants_are_reported_while_the_game_is_shown() {
        LockstepPeer local = new LockstepPeer(0);
        LockstepPeer other = new LockstepPeer(1);
        Game game = createGame();
        SessionRoster roster = SessionRoster.of(List.of(local, other), Arrays.asList(game.getPlayer(0), null), local);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(local, other));
        NetworkEvents events = new NetworkEvents();
        NetworkEvents changedEvents = new NetworkEvents();
        LockstepSession lockstep = new LockstepSession(game, network.getTransport(local), createCommands(), roster, new TurnSchedule(1, 1), events);
        WorkScope work = new DirectWorkService().getRoot();
        SimulationPacer pacer = createPacer();
        SyncMismatch mismatch = SyncMismatch.ofNoLocalValue(other, 1, 1L);

        this.stage.show(SessionFactory.createNetwork(work, lockstep, createCommands(), game.getPlayer(0)), pacer);

        events.onDesynced(mismatch, 2, 1);
        events.onDesynced(mismatch, 3, 2);
        events.onDeparted(new PeerDeparture(other, DepartureKind.LEFT, DepartureReason.LEAVE), 4);
        events.onDeparted(new PeerDeparture(local, DepartureKind.DROPPED, DepartureReason.NONE), 5);

        Assertions.assertEquals(List.of("shown", "desynced 2 1", "desynced 3 2", "departed 1 4"), this.log.calls);

        this.log.calls.clear();
        this.stage.show(SessionFactory.createNetwork(work, lockstep, createCommands(), game.getPlayer(0), new LocalInputs(), lockstep,
                                                     changedEvents), pacer);

        events.onDesynced(mismatch, 6, 3);
        changedEvents.onDesynced(mismatch, 7, 4);

        this.stage.leave();

        changedEvents.onDesynced(mismatch, 8, 5);

        Assertions.assertEquals(List.of("changed", "desynced 7 4", "ended left", "left"), this.log.calls);
    }

    @Test
    void a_network_game_ends_when_the_other_participants_drop_the_local_one() {
        LockstepPeer local = new LockstepPeer(0);
        LockstepPeer other = new LockstepPeer(1);

        for (boolean decided : new boolean[]{false, true}) {
            Simulation simulation = new Simulation(createGame());
            Player player = simulation.getGame().getPlayer(0);
            DepartureStatus status = new DepartureStatus(SessionRoster.of(List.of(local, other), Arrays.asList(player, null), local));
            SimulationDriver driver = new SimulationDriver() {
                @Override
                public @NotNull Simulation getSimulation() {
                    return simulation;
                }

                @Override
                public boolean runTick() {
                    return false;
                }
            };

            this.stage.show(SessionFactory.createNetwork(new DirectWorkService().getRoot(), driver, createCommands(), player, new LocalInputs(),
                                                         status, new NetworkEvents()), createPacer());

            if (decided) {
                simulation.getGame().getOutcome().decide(player, PlayerOutcome.DEFEAT);
            }

            status.departures.add(new PeerDeparture(other, DepartureKind.DROPPED, DepartureReason.NONE));
            status.departures.add(new PeerDeparture(local, DepartureKind.LEFT, DepartureReason.LEAVE));
            this.updateStage();

            Assertions.assertNull(this.stage.findEnd(), "the local participant was not dropped");

            status.departures.add(new PeerDeparture(local, DepartureKind.DROPPED, DepartureReason.NONE));
            this.updateStage();

            Assertions.assertEquals(decided ? SimulationEnd.OUTCOME_REASON : SimulationEnd.DROPPED_REASON,
                                    Objects.requireNonNull(this.stage.findEnd()).getReason());
        }
    }

    @Test
    void a_replay_ends_at_the_end_of_the_player_that_the_driver_of_the_game_contains() throws IOException {
        ReplayStart.Factory starts = () -> new ReplayStart(new Simulation(createGame()), TickInputs.NONE, ReplayEnd.atTick(TICKS));
        ReplayPlayer player = new ReplayPlayer(starts, ReplayPlayer.PauseMode.NO_TICKS, TICKS);
        SimulationDriver driver = new SimulationDriver() {
            @Override
            public @NotNull Simulation getSimulation() {
                return player.getSimulation();
            }

            @Override
            public boolean runTick() {
                return player.runTick();
            }
        };

        this.stage.show(SessionFactory.createReplay(new DirectWorkService().getRoot(), driver, player, createCommands()), player.getPacer());
        this.stage.beginUpdate();

        while (!player.isFinished()) {
            player.update(TICK_MILLIS);
        }

        this.stage.endUpdate();

        SimulationEnd first = this.stage.findEnd();

        Assertions.assertEquals(SimulationEnd.FINISHED_REASON, Objects.requireNonNull(first).getReason());

        this.stage.beginUpdate();
        player.seek(TICKS - 1);

        Assertions.assertNull(this.stage.findEnd(), "the replay went back before its end");

        this.stage.endUpdate();

        Assertions.assertNull(this.stage.findEnd(), "the replay is not finished");

        this.stage.beginUpdate();
        player.seek(TICKS);
        this.stage.endUpdate();

        SimulationEnd second = this.stage.findEnd();

        Assertions.assertEquals(SimulationEnd.FINISHED_REASON, Objects.requireNonNull(second).getReason());
        Assertions.assertNotSame(first, second, "the replay ended again");
    }

    @Test
    void the_end_of_a_game_left_in_an_opening_follows_its_removal() {
        this.stage.beginOpening();
        this.stage.show(createLocal(), createPacer());
        this.stage.leave();

        Assertions.assertEquals(List.of("shown", "left"), this.log.calls);

        this.stage.endOpening();

        Assertions.assertEquals(List.of("shown", "left", "ended left"), this.log.calls);
    }

    @Test
    void a_listener_can_remove_itself_during_a_call() {
        GameStageListener once = new GameStageListener() {
            @Override
            public void onShown(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
                GameStageTest.this.log.calls.add("once");
                GameStageTest.this.stage.removeListener(this);
            }
        };

        this.stage.removeListener(this.log);
        this.stage.addListener(once);
        this.stage.addListener(this.log);
        this.stage.show(createLocal(), createPacer());
        this.stage.show(createLocal(), createPacer());

        Assertions.assertEquals(List.of("once", "shown", "ended left", "left", "shown"), this.log.calls);
    }
}

package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Tests the engine tick skeleton as the simulation runs it: command application point, tick number and game time, phase order, schedules and
 * periods, random range, periodic hash, failure, the end of a failure by a restore to the failed tick or an earlier one, and the request to end
 * the running tick.
 */
final class TickRunnerTest {
    private static final int EARLIER_TICK = 2;
    private static final int FAILED_TICK = 4;
    private static final int LATER_TICK = 6;
    private static final long TIME_LIMIT = 200L;

    /**
     * A phase of the setup ticks and the running ticks that fails while asked to.
     */
    private static final class FailingPhase implements TickPhase {
        private boolean failing;

        private FailingPhase() {
            this.failing = false;
        }

        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return PhaseSchedule.RUNNING_AND_SETUP;
        }

        @Override
        public void run(@NotNull Game game) {
            if (this.failing) {
                throw Exceptions.newIllegalStateException("The phase fails.");
            }
        }
    }

    /**
     * Runs an action of the test in the setup ticks and the running ticks.
     */
    private static final class ActionPhase implements TickPhase {
        private @NotNull Consumer<@NotNull TickRunner> action;

        private ActionPhase() {
            this.action = runner -> {
            };
        }

        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return PhaseSchedule.RUNNING_AND_SETUP;
        }

        @Override
        public void run(@NotNull Game game) {
            this.action.accept(game.getTickRunner());
        }
    }

    /**
     * Records its name, the tick number, the game time and the random gate when it runs.
     */
    private static final class RecordingPhase implements TickPhase {
        private final @NotNull String name;
        private final @NotNull PhaseSchedule schedule;
        private final @NotNull List<@NotNull String> log;

        private RecordingPhase(@NotNull String name, @NotNull PhaseSchedule schedule, @NotNull List<@NotNull String> log) {
            this.name     = name;
            this.schedule = schedule;
            this.log      = log;
        }

        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return this.schedule;
        }

        @Override
        public void run(@NotNull Game game) {
            GameClock clock = game.getClock();

            this.log.add(this.name + " " + clock.getTick() + "/" + clock.getGameTime() + (game.getRandom().isActive() ? " active" : " inactive"));
        }
    }

    /**
     * Holds two phases of one system.
     */
    private static final class TwoPhaseSystem implements GameSystem {
        private final @NotNull List<@NotNull String> log;
        private final @NotNull TickPhase first;
        private final @NotNull TickPhase second;

        private TwoPhaseSystem(@NotNull List<@NotNull String> log) {
            this.log    = log;
            this.first  = game -> this.log.add("first " + game.getClock().getGameTime());
            this.second = game -> this.log.add("second " + game.getClock().getGameTime());
        }

        @Override
        public void attach(@NotNull Game game) {
        }
    }

    @Test
    void system_phases_should_resolve_once_per_game_through_their_selectors() {
        List<String> log = new ArrayList<>();
        SystemKey<TwoPhaseSystem> key = SystemKey.of("twoPhases", TwoPhaseSystem.class);
        GameDefinition definition = new GameDefinition.Builder().useSystem(key, context -> new TwoPhaseSystem(log))
                                                                .addTickPhase(key, system -> system.second)
                                                                .addTickPhase(key, system -> system.first)
                                                                .build();
        Game game = Game.create(definition, createSetup());

        new Simulation(game).tick();

        Assertions.assertEquals(List.of("second 1", "first 1"), log);
        Assertions.assertSame(game.getSystem(key).second, game.getTickRunner().getPhases().get(0));
    }

    @Test
    void run_tick_should_apply_commands_then_advance_and_run_phases_in_order() {
        List<String> log = new ArrayList<>();
        Game game = createGame(log);
        Simulation simulation = new Simulation(game, (commandGame, tick, sink) -> {
            GameClock clock = commandGame.getClock();

            log.add("commands " + tick + "/" + clock.getTick() + "/" + clock.getGameTime());
        });

        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(List.of("commands 0/0/0", "running 0/1 active", "paused 0/1 active", "setup 0/1 active", "every 0/1 active",
                                        "commands 1/1/1", "running 1/2 active", "paused 1/2 active", "setup 1/2 active", "every 1/2 active"), log);
        Assertions.assertEquals(2, game.getClock().getTick());
        Assertions.assertEquals(2, game.getClock().getGameTime());
        Assertions.assertFalse(game.getRandom().isActive());
    }

    @Test
    void a_phase_with_a_period_runs_in_the_ticks_whose_game_time_leaves_its_offset() {
        List<String> log = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder()
                .addTickPhase(new RecordingPhase("third", PhaseSchedule.RUNNING.withPeriod(3, 1), log))
                .build();
        Simulation simulation = new Simulation(Game.create(definition, createSetup()));

        for (int tick = 0; tick < 7; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of("third 0/1 active", "third 3/4 active", "third 6/7 active"), log);
        Assertions.assertEquals(3, PhaseSchedule.RUNNING.withPeriod(3, 1).getPeriod());
        Assertions.assertEquals(1, PhaseSchedule.RUNNING.withPeriod(3, 1).getOffset());
        Assertions.assertTrue(PhaseSchedule.RUNNING_AND_PAUSED.withPeriod(2, 0).isRunWhilePaused());
        Assertions.assertThrows(IllegalArgumentException.class, () -> PhaseSchedule.RUNNING.withPeriod(0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> PhaseSchedule.RUNNING.withPeriod(3, 3));
    }

    @Test
    void paused_and_setup_ticks_run_their_phases_without_advancing_the_game_time() {
        List<String> log = new ArrayList<>();
        Game game = createGame(log);
        Simulation simulation = new Simulation(game);

        simulation.setupTick();
        game.getClock().setPaused(true);
        simulation.tick();

        Assertions.assertEquals(List.of("setup 0/0 active", "every 0/0 active", "paused 0/0 active", "every 0/0 active"), log);
        Assertions.assertEquals(1, game.getClock().getTick(), "a paused tick counts, a setup tick does not");
        Assertions.assertEquals(0, game.getClock().getGameTime());
        Assertions.assertFalse(game.getRandom().isActive());
    }

    @Test
    void a_held_tick_runs_its_commands_and_the_paused_phases_and_keeps_the_game_pause_flag() {
        List<String> log = new ArrayList<>();
        Game game = createGame(log);
        Simulation simulation = new Simulation(game, (commandGame, tick, sink) -> log.add("commands held " + commandGame.getClock().isHeld()));
        long hash = simulation.computeTickHash();

        game.getClock().holdTick();

        Assertions.assertEquals(hash, simulation.computeTickHash(), "the hold is not hashed");

        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(List.of("commands held true", "paused 0/0 active", "every 0/0 active",
                                        "commands held false", "running 1/1 active", "paused 1/1 active", "setup 1/1 active", "every 1/1 active"),
                                log);
        Assertions.assertFalse(game.getClock().isPaused(), "the game's own pause flag stays");
        Assertions.assertFalse(game.getClock().isHeld(), "the hold ends with its tick");
        Assertions.assertEquals(2, game.getClock().getTick());
        Assertions.assertEquals(1, game.getClock().getGameTime());
    }

    @Test
    void periodic_hash_should_report_the_hash_between_ticks_of_every_interval_tick() {
        Game game = createGame(new ArrayList<>());
        Simulation simulation = new Simulation(game);
        List<Integer> ticks = new ArrayList<>();
        List<Long> hashes = new ArrayList<>();
        List<Long> between = new ArrayList<>();

        simulation.setHashListener((tick, hash) -> {
            ticks.add(tick);
            hashes.add(hash);
        }, HashSchedule.every(2));

        for (int tick = 0; tick < 4; tick++) {
            between.add(simulation.computeTickHash());
            simulation.tick();
        }

        game.getClock().setPaused(true);
        between.add(simulation.computeTickHash());
        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(List.of(2, 4), ticks);
        Assertions.assertEquals(List.of(between.get(2), between.get(4)), hashes);
        Assertions.assertNotEquals(hashes.get(0), hashes.get(1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> HashSchedule.every(0));
    }

    @Test
    void failing_phase_should_fail_the_game() {
        GameDefinition definition = new GameDefinition.Builder().addTickPhase(game -> {
            throw Exceptions.newIllegalStateException("The phase fails.");
        }).build();
        Game game = Game.create(definition, createSetup());
        Simulation simulation = new Simulation(game);

        Assertions.assertThrows(IllegalStateException.class, simulation::tick);
        Assertions.assertTrue(simulation.isFailed());
        Assertions.assertTrue(game.getTickRunner().isFailed());
        Assertions.assertFalse(game.getRandom().isActive());
        Assertions.assertThrows(IllegalStateException.class, simulation::tick);
        Assertions.assertThrows(IllegalStateException.class, simulation::setupTick);
    }

    @Test
    void restore_should_end_a_failure_of_the_restored_tick_or_a_later_one_and_the_same_inputs_fail_again() throws IOException {
        boolean[] failing = {false};
        Game game = createGame(new ArrayList<>());
        Simulation simulation = new Simulation(game, (commandGame, tick, sink) -> {
            if (failing[0] && tick == FAILED_TICK) {
                throw Exceptions.newIllegalStateException("The commands of tick {0} fail.", tick);
            }
        });
        StateSnapshotBuffer earlier = new StateSnapshotBuffer();
        StateSnapshotBuffer failed = new StateSnapshotBuffer();
        StateSnapshotBuffer later = new StateSnapshotBuffer();

        runTo(simulation, EARLIER_TICK);
        earlier.capture(game, true);
        runTo(simulation, FAILED_TICK);
        failed.capture(game, true);
        runTo(simulation, LATER_TICK);
        later.capture(game, true);

        simulation.restore(failed, false);
        failing[0] = true;

        Assertions.assertThrows(IllegalStateException.class, simulation::tick);
        Assertions.assertTrue(simulation.isFailed());

        simulation.restore(later, false);

        Assertions.assertTrue(simulation.isFailed(), "a restore to a tick after the failed one keeps the failure");
        Assertions.assertThrows(IllegalStateException.class, simulation::tick);

        simulation.restore(failed, false);

        Assertions.assertFalse(simulation.isFailed(), "a restore to the failed tick ends the failure");
        Assertions.assertThrows(IllegalStateException.class, simulation::tick, "the same inputs fail the same tick again");
        Assertions.assertTrue(simulation.isFailed());

        simulation.restore(earlier, false);

        Assertions.assertFalse(simulation.isFailed(), "a restore to an earlier tick ends the failure");
        Assertions.assertEquals(EARLIER_TICK, simulation.getTick());

        runTo(simulation, FAILED_TICK);

        Assertions.assertEquals(failed.getStateHash(), simulation.computeTickHash(), "the restored game runs its ticks again");
        Assertions.assertThrows(IllegalStateException.class, simulation::tick);
        Assertions.assertTrue(game.getTickRunner().isFailed());
    }

    @Test
    void restore_should_keep_the_failure_of_a_setup_tick() throws IOException {
        FailingPhase phase = new FailingPhase();
        Game game = Game.create(new GameDefinition.Builder().addTickPhase(phase).build(), createSetup());
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer start = new StateSnapshotBuffer();

        start.capture(game, true);
        phase.failing = true;

        Assertions.assertThrows(IllegalStateException.class, simulation::setupTick);

        phase.failing = false;
        simulation.restore(start, false);

        Assertions.assertTrue(simulation.isFailed(), "no restore runs the setup ticks again");
        Assertions.assertThrows(IllegalStateException.class, simulation::tick);
    }

    @Test
    void a_request_reaches_only_the_running_tick() {
        ActionPhase phase = new ActionPhase();
        Simulation simulation = new Simulation(Game.create(new GameDefinition.Builder().addTickPhase(phase).build(), createSetup()));
        TickRunner runner = simulation.getGame().getTickRunner();

        Assertions.assertEquals(TickRunner.NO_RUNNING_TICK, runner.getRunningTick());
        Assertions.assertFalse(runner.requestStop(0, TIME_LIMIT), "the tick does not run yet");

        phase.action = running -> {
            Assertions.assertFalse(running.isStopRequested());
            Assertions.assertEquals(0, running.getRunningTick());
            Assertions.assertFalse(running.requestStop(1, TIME_LIMIT), "another tick runs");
            Assertions.assertFalse(running.requestStop(TickRunner.NO_RUNNING_TICK, TIME_LIMIT));
            Assertions.assertFalse(running.isStopRequested());
            Assertions.assertTrue(running.requestStop(0, TIME_LIMIT));
            Assertions.assertTrue(running.requestStop(0, TIME_LIMIT), "a repeated request");
            Assertions.assertTrue(running.isStopRequested());
        };

        simulation.tick();

        Assertions.assertFalse(runner.isStopRequested(), "the tick ended");
        Assertions.assertFalse(runner.requestStop(0, TIME_LIMIT), "the tick ended");

        phase.action = running -> {
            Assertions.assertFalse(running.requestStop(0, TIME_LIMIT), "the request for the earlier tick");
            Assertions.assertFalse(running.isStopRequested());
        };

        simulation.tick();

        Assertions.assertFalse(runner.isFailed());
        Assertions.assertEquals(2, simulation.getTick());
    }

    @Test
    void a_tick_refuses_requests_until_its_end() {
        ActionPhase phase = new ActionPhase();
        Simulation simulation = new Simulation(Game.create(new GameDefinition.Builder().addTickPhase(phase).build(), createSetup()));
        TickRunner runner = simulation.getGame().getTickRunner();

        runner.refuseStop();

        phase.action = running -> {
            running.refuseStop();

            Assertions.assertTrue(running.isStopRefused());
            Assertions.assertFalse(running.requestStop(0, TIME_LIMIT));
            Assertions.assertFalse(running.isStopRequested());
            Assertions.assertEquals(0, running.getRunningTick());
        };

        simulation.tick();

        Assertions.assertFalse(runner.isStopRefused());

        phase.action = running -> {
            Assertions.assertFalse(running.isStopRefused(), "the refusal ended with its tick");
            Assertions.assertTrue(running.requestStop(1, TIME_LIMIT));

            running.refuseStop();

            Assertions.assertTrue(running.isStopRequested(), "an earlier request stays");
            Assertions.assertTrue(running.isStopRefused());
            Assertions.assertEquals(1, running.getRunningTick());
        };

        simulation.tick();
    }

    @Test
    void a_setup_tick_receives_no_request() {
        ActionPhase phase = new ActionPhase();
        Simulation simulation = new Simulation(Game.create(new GameDefinition.Builder().addTickPhase(phase).build(), createSetup()));

        phase.action = running -> {
            Assertions.assertEquals(TickRunner.NO_RUNNING_TICK, running.getRunningTick());
            Assertions.assertFalse(running.requestStop(0, TIME_LIMIT));
            Assertions.assertFalse(running.isStopRequested());
        };

        simulation.setupTick();
    }

    @Test
    void a_stopped_loop_fails_the_tick_until_a_restore() throws IOException {
        ActionPhase phase = new ActionPhase();
        Game game = Game.create(new GameDefinition.Builder().addTickPhase(phase).build(), createSetup());
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer start = new StateSnapshotBuffer();

        start.capture(game, true);

        phase.action = running -> {
            Assertions.assertTrue(running.requestStop(0, TIME_LIMIT));

            if (running.isStopRequested()) {
                throw StalledTickException.create(running);
            }
        };

        StalledTickException thrown = Assertions.assertThrows(StalledTickException.class, simulation::tick);

        Assertions.assertEquals(0, thrown.getTick());
        Assertions.assertEquals(TIME_LIMIT, thrown.getTimeLimit());
        Assertions.assertSame(thrown, game.getTickRunner().findFailure());
        Assertions.assertSame(thrown, StalledTickException.find(Exceptions.newIllegalStateException(thrown, "The game failed.")));
        Assertions.assertFalse(game.getTickRunner().isStopRequested(), "the request ends with the tick");
        Assertions.assertThrows(IllegalStateException.class, simulation::tick);
        Assertions.assertSame(thrown, game.getTickRunner().findFailure(), "a refused tick keeps the failure");

        phase.action = running -> Assertions.assertFalse(running.isStopRequested());

        simulation.restore(start, false);

        Assertions.assertNull(game.getTickRunner().findFailure());

        simulation.tick();

        Assertions.assertEquals(1, simulation.getTick());
    }

    private static void runTo(@NotNull Simulation simulation, int tick) {
        while (simulation.getTick() < tick) {
            simulation.tick();
        }
    }

    private static @NotNull Game createGame(@NotNull List<@NotNull String> log) {
        GameDefinition definition = new GameDefinition.Builder()
                .addTickPhase(new RecordingPhase("running", PhaseSchedule.RUNNING, log))
                .addTickPhase(new RecordingPhase("paused", PhaseSchedule.RUNNING_AND_PAUSED, log))
                .addTickPhase(new RecordingPhase("setup", PhaseSchedule.RUNNING_AND_SETUP, log))
                .addTickPhase(new RecordingPhase("every", PhaseSchedule.EVERY_TICK, log))
                .build();

        return Game.create(definition, createSetup());
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build();
    }
}

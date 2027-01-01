package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Tests the times at which a {@link TickWatch} reports a tick and requests its end, on a clock of the test.
 */
final class TickWatchTest {
    private static final long LIMIT = 800L;
    private static final long PERIOD = 100L;
    private static final int STALL_PERIODS = (int) (TickWatch.STALL_MILLIS / PERIOD);

    /**
     * Runs ticks of a simulation, which the test can replace.
     */
    private static final class ReplacedDriver implements SimulationDriver {
        private @NotNull Simulation simulation;

        private ReplacedDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        @Override
        public boolean runTick() {
            this.simulation.tick();

            return true;
        }
    }

    /**
     * Shows a game whose phase is an action of the test, and checks its ticks with a watch.
     */
    private static final class WatchScenario {
        private final @NotNull GameStage stage;
        private final @NotNull ReplacedDriver driver;
        private final @NotNull GameSession session;

        private final @NotNull TickWatch watch;
        private final @NotNull List<@NotNull String> stalled;
        private final @NotNull List<@NotNull String> ignored;

        private long limit;
        private long millis;
        private @NotNull Runnable action;

        private WatchScenario() {
            CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

            commands.freeze();

            this.stage   = new GameStage();
            this.driver  = new ReplacedDriver(this.createSimulation());
            this.session = SessionFactory.createReplay(new DirectWorkService().getRoot(), this.driver, commands);

            this.watch   = new TickWatch(this.stage, () -> this.limit, () -> TimeUnit.MILLISECONDS.toNanos(this.millis));
            this.stalled = new ArrayList<>();
            this.ignored = new ArrayList<>();

            this.limit  = LIMIT;
            this.millis = 0L;
            this.action = () -> {
            };

            this.watch.addListener(new TickWatch.Listener() {
                @Override
                public void onTickStalled(int tick, long elapsed) {
                    WatchScenario.this.stalled.add(tick + ": " + elapsed);
                }

                @Override
                public void onStopIgnored(int tick, long elapsed) {
                    WatchScenario.this.ignored.add(tick + ": " + elapsed);
                }
            });

            this.stage.show(this.session, new SimulationPacer(TickRate.ofMillis(1)));
        }

        private @NotNull Simulation createSimulation() {
            TickPhase phase = game -> this.action.run();
            GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build();

            return new Simulation(Game.create(new GameDefinition.Builder().addTickPhase(phase).build(), setup));
        }

        private @NotNull TickRunner getRunner() {
            return this.session.getGame().getTickRunner();
        }

        /**
         * Checks once per period.
         */
        private void check(int periods) {
            for (int period = 0; period < periods; period++) {
                this.watch.check();

                this.millis += PERIOD;
            }
        }

        private void runTick(@NotNull Runnable action) {
            this.action = action;

            this.session.runTick();
        }

        private void assertNoReport() {
            Assertions.assertEquals(List.of(), this.stalled);
            Assertions.assertEquals(List.of(), this.ignored);
        }
    }

    @Test
    void a_tick_receives_the_request_after_its_limit_and_the_listener_is_called_one_limit_later() {
        WatchScenario scenario = new WatchScenario();

        Assertions.assertEquals(PERIOD, scenario.watch.check());

        scenario.runTick(() -> {
            scenario.check(8);

            Assertions.assertFalse(scenario.getRunner().isStopRequested());

            scenario.check(1);

            Assertions.assertTrue(scenario.getRunner().isStopRequested());

            scenario.check(7);
            scenario.assertNoReport();
            scenario.check(20);
        });

        Assertions.assertEquals(List.of("0: " + 2 * LIMIT), scenario.ignored);
        Assertions.assertEquals(List.of(), scenario.stalled, "the tick ended before the time of a stall");
    }

    @Test
    void a_stalled_tick_is_reported_once_with_and_without_a_limit() {
        for (long limit : new long[]{SimulationAdvance.NO_TIME_LIMIT, 2 * TickWatch.STALL_MILLIS}) {
            WatchScenario scenario = new WatchScenario();

            scenario.limit = limit;

            scenario.runTick(() -> {
                scenario.check(STALL_PERIODS);
                scenario.assertNoReport();
                scenario.check(STALL_PERIODS / 2);

                Assertions.assertFalse(scenario.getRunner().isStopRequested());
            });

            Assertions.assertEquals(List.of("0: " + TickWatch.STALL_MILLIS), scenario.stalled);
            Assertions.assertEquals(List.of(), scenario.ignored);
        }
    }

    @Test
    void a_failed_listener_does_not_stop_the_watch() {
        WatchScenario scenario = new WatchScenario();
        List<Integer> calls = new ArrayList<>();
        TickWatch.Listener removed = new TickWatch.Listener() {
            @Override
            public void onTickStalled(int tick, long millis) {
                calls.add(tick);

                throw Exceptions.newIllegalStateException("The listener fails.");
            }
        };

        scenario.limit = SimulationAdvance.NO_TIME_LIMIT;

        scenario.watch.addListener(removed);
        scenario.runTick(() -> scenario.check(STALL_PERIODS + 1));
        scenario.watch.removeListener(removed);
        scenario.runTick(() -> scenario.check(STALL_PERIODS + 1));

        Assertions.assertEquals(List.of(0), calls);
        Assertions.assertEquals(2, scenario.stalled.size());
    }

    @Test
    void the_time_of_each_tick_is_measured_separately() {
        WatchScenario scenario = new WatchScenario();

        for (int tick = 0; tick < 3; tick++) {
            scenario.runTick(() -> {
                scenario.check(8);

                Assertions.assertFalse(scenario.getRunner().isStopRequested());
            });
        }

        scenario.check(STALL_PERIODS + 1);
        scenario.assertNoReport();
    }

    @Test
    void a_tick_that_runs_again_after_a_restore_receives_its_own_request() throws IOException {
        WatchScenario scenario = new WatchScenario();
        Simulation simulation = scenario.driver.getSimulation();
        StateSnapshotBuffer start = new StateSnapshotBuffer();

        start.capture(simulation.getGame(), true);

        Assertions.assertThrows(StalledTickException.class, () -> scenario.runTick(() -> {
            scenario.check(9);

            Assertions.assertTrue(scenario.getRunner().isStopRequested());

            throw StalledTickException.create(scenario.getRunner());
        }));

        simulation.restore(start, false);

        scenario.runTick(() -> {
            scenario.check(8);

            Assertions.assertFalse(scenario.getRunner().isStopRequested());

            scenario.check(1);

            Assertions.assertTrue(scenario.getRunner().isStopRequested());
        });
        scenario.assertNoReport();
    }

    @Test
    void a_tick_that_refuses_requests_is_neither_ended_nor_reported() {
        WatchScenario scenario = new WatchScenario();

        scenario.runTick(() -> {
            scenario.getRunner().refuseStop();
            scenario.check(2 * STALL_PERIODS);

            Assertions.assertFalse(scenario.getRunner().isStopRequested());
        });
        scenario.runTick(() -> {
            scenario.check(9);

            Assertions.assertTrue(scenario.getRunner().isStopRequested());

            scenario.getRunner().refuseStop();
            scenario.check(2 * STALL_PERIODS);
        });
        scenario.assertNoReport();
    }

    @Test
    void the_watch_follows_the_simulation_of_the_shown_game() {
        WatchScenario scenario = new WatchScenario();

        scenario.driver.simulation = scenario.createSimulation();

        scenario.stage.beginUpdate();
        scenario.stage.endUpdate();
        scenario.runTick(() -> {
            scenario.check(9);

            Assertions.assertTrue(scenario.getRunner().isStopRequested());
        });

        scenario.stage.leave();
        scenario.runTick(() -> {
            scenario.check(STALL_PERIODS + 1);

            Assertions.assertFalse(scenario.getRunner().isStopRequested(), "the game was left");
        });
        scenario.assertNoReport();
    }
}

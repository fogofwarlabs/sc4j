package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.*;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Tests that a local game goes back to a {@link SimulationState} with its queued commands, its recorder and the parts beside it.
 */
final class SimulationStateTest {
    private static final int SAVE_TICK = 220;
    private static final int TICKS = 150;
    private static final int ORDER_DELAY = 30;

    /**
     * Records nothing and saves no state.
     */
    private static final class StatelessRecorder implements TickRecorder {
        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        }
    }

    private static @NotNull List<@NotNull Long> run(@NotNull GameSession session, int ticks) {
        List<Long> hashes = new ArrayList<>();

        for (int tick = 0; tick < ticks; tick++) {
            Assertions.assertTrue(session.runTick());

            hashes.add(session.getGame().computeStateHash());
        }

        return hashes;
    }


    private final @NotNull LockstepGameScenario scenario;
    private final @NotNull Game game;
    private final @NotNull GameSession session;

    SimulationStateTest() throws IOException {
        this.scenario = new LockstepGameScenario();
        this.game     = this.scenario.createGame(this.scenario.createSetup(LockstepGameScenario.SEED));
        this.session  = SessionFactory.createLocal(new DirectWorkService().getRoot(), this.game, this.scenario.getCommands(),
                                                   this.scenario.getScoutPlayer(this.game));
    }

    @Test
    void a_game_goes_back_to_the_state_any_number_of_times() {
        run(this.session, SAVE_TICK);
        this.orderScout();

        try (SimulationState state = this.session.getDriver().saveState()) {
            long savedHash = this.game.computeStateHash();
            long savedSharedHash = this.game.computeSharedStateHash();
            List<Long> first = run(this.session, TICKS);

            for (int count = 0; count < 2; count++) {
                state.restore();

                Assertions.assertEquals(SAVE_TICK, state.getTick());
                Assertions.assertEquals(SAVE_TICK, this.session.getSimulation().getTick());
                Assertions.assertEquals(savedHash, this.game.computeStateHash());
                Assertions.assertEquals(savedSharedHash, this.game.computeSharedStateHash());
                Assertions.assertEquals(first, run(this.session, TICKS), "the queued order runs again");
            }

            state.restore();

            List<Long> other = run(this.session, ORDER_DELAY);

            this.orderScout();
            other.addAll(run(this.session, TICKS - ORDER_DELAY));

            Assertions.assertNotEquals(first, other, "another order plays another game");
        }
    }

    @Test
    void a_recorded_replay_contains_the_ticks_before_the_state_and_after_the_restore() throws IOException {
        GameSetupCodec setupCodec = new GameSetupCodec(List.of(this.scenario.getScenario().getWardens(), this.scenario.getScenario().getRaiders()),
                                                       List.of());
        EngineReplayFormat format = new EngineReplayFormat(ReplayGameScenario.createIdentity("1.0.0", 1), this.scenario.getCommands(), setupCodec);
        ReplayRecorder recorder = format.createRecorder(this.game, ReplayGameScenario.CHECKPOINT_INTERVAL);

        this.session.getSimulation().setRecorder(recorder);

        SimulationState start = this.session.getDriver().saveState();

        run(this.session, SAVE_TICK);
        this.orderScout();
        run(this.session, ORDER_DELAY);

        SimulationState state = this.session.getDriver().saveState();

        this.orderScout();
        run(this.session, TICKS);

        // Another game is played past the later state before going back to it.
        start.restore();
        run(this.session, TICKS);
        this.orderScout();
        run(this.session, SAVE_TICK);
        state.restore();
        run(this.session, ORDER_DELAY);
        this.orderScout();
        run(this.session, ORDER_DELAY);

        EngineReplay replay = format.read(format.write(recorder.createReplay()));
        ReplayInputs inputs = replay.createInputs(null);
        ReplayPlayer player = new ReplayPlayer(this.scenario.createGame(replay.getSetup()), inputs, replay.getEndTick());

        while (player.runTick()) {
            Assertions.assertTrue(player.getSimulation().getTick() <= replay.getEndTick());
        }

        Assertions.assertEquals(SAVE_TICK + 3 * ORDER_DELAY, replay.getEndTick());
        Assertions.assertEquals(2, replay.getCommandCount());
        Assertions.assertEquals(0, inputs.getMismatchCount());
        Assertions.assertEquals(this.game.computeStateHash(), player.getSimulation().computeTickHash());
    }

    @Test
    void a_part_beside_the_game_goes_back_before_the_listeners_are_called() {
        Simulation simulation = this.session.getSimulation();
        List<String> calls = new ArrayList<>();

        simulation.addStatePart(() -> () -> calls.add("part at tick " + this.game.getClock().getTick()));
        simulation.addTickListener(new TickListener() {
            @Override
            public void onTick(@NotNull Game game, int tick) {
            }

            @Override
            public void onRestore(@NotNull Game game, int tick) {
                calls.add("listener at tick " + tick);
            }
        });

        SimulationState state = this.session.getDriver().saveState();

        run(this.session, 1);
        state.restore();

        Assertions.assertEquals(List.of("part at tick 0", "listener at tick 0"), calls);
    }

    @Test
    void a_closed_state_and_a_part_that_cannot_go_back_leave_the_game_unchanged() {
        SimulationState closed = this.session.getDriver().saveState();

        closed.close();
        this.session.getSimulation().addStatePart(() -> new StatePart.SavedValues() {
            @Override
            public void checkRestore() {
                throw Exceptions.newIllegalStateException("The part cannot go back.");
            }

            @Override
            public void restore() {
                Assertions.fail("a refused part is not restored");
            }
        });

        SimulationState refused = this.session.getDriver().saveState();

        run(this.session, ORDER_DELAY);

        long hash = this.game.computeStateHash();

        Assertions.assertThrows(IllegalStateException.class, closed::restore);
        Assertions.assertThrows(IllegalStateException.class, refused::restore);
        Assertions.assertTrue(closed.isClosed());
        Assertions.assertEquals(hash, this.game.computeStateHash());
    }

    @Test
    void a_game_whose_recorder_saves_no_state_is_refused() {
        this.session.getSimulation().setRecorder(new StatelessRecorder());

        Assertions.assertThrows(IllegalStateException.class, this.session.getDriver()::saveState);
    }

    private void orderScout() {
        CommandSink sink = Objects.requireNonNull(this.session.findCommandSink());

        Assertions.assertNotNull(this.scenario.findScout(this.game));

        this.scenario.submitScoutOrder(this.game, sink);
    }
}

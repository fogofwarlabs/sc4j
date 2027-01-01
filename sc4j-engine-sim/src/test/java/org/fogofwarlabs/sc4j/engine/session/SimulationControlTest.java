package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.simulation.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Tests that a {@link SimulationControl} holds the game of a stage and the client time, runs the ticks of an advance and stops it at
 * the end of the game.
 */
final class SimulationControlTest {
    private static final long CLOCK_START = 600_000L;

    private static final int TICK_MILLIS = 42;
    private static final int LONG_TICK_MILLIS = 100;
    private static final int MAXIMUM_FRAME_MILLIS = 42;
    private static final int UNTIMED_TICK_MILLIS = 16;
    private static final int FILM_TICKS_PER_SECOND = 24;
    private static final long SECOND_MILLIS = 1000L;
    private static final long FRAME_MILLIS = 16L;
    private static final int FRAME_LIMIT = 1000;

    private static final int TICKS = 5;
    private static final int LOADING_FRAMES = 7;
    private static final int WAITING_FRAMES = 4;
    private static final int DELAY_DRAW_FRAMES = 7;
    private static final int DELAY_DRAWS = 3;
    private static final long TICK_TIME_LIMIT = 200L;
    private static final int REPLAY_TICKS = 6;
    private static final int SEEK_TICK = 4;

    private static final @NotNull SystemKey<UnsavedSystem> KEY = SystemKey.of("unsaved", UnsavedSystem.class);

    /**
     * Runs the frames of a client: advances the host time, updates the pacer of the played session and counts the drawn frames. Fails after
     * {@value #FRAME_LIMIT} frames.
     */
    private static final class FrameLoop {
        private final @NotNull GameStage stage;
        private final @NotNull SimulationControl control;

        private @Nullable GameSession session;
        private @Nullable SimulationPacer pacer;

        private long hostTime;
        private long time;

        private int frames;
        private int drawnFrames;

        private FrameLoop() {
            this.stage   = new GameStage();
            this.control = new SimulationControl(this.stage);

            this.session = null;
            this.pacer   = null;

            this.hostTime = 0L;
            this.time     = 0L;

            this.frames      = 0;
            this.drawnFrames = 0;
        }

        /**
         * Plays a session from the next update on and shows it on the stage.
         */
        private void play(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            this.session = session;
            this.pacer   = pacer;

            this.stage.show(session, pacer);
        }

        private void runFrame() {
            GameSession playing = this.session;

            this.runFrame(() -> {
                if (playing != null) {
                    this.update(playing);
                }
            });
        }

        /**
         * Runs one frame with an update of the caller.
         */
        private void runFrame(@NotNull Runnable update) {
            Assertions.assertTrue(this.frames < FRAME_LIMIT, "the frame limit is not reached");

            this.hostTime += FRAME_MILLIS;

            this.control.beginFrame(this.hostTime);

            this.time = this.control.getTime(this.hostTime);

            this.stage.beginUpdate();
            update.run();
            this.stage.endUpdate();
            this.control.endUpdate();

            this.frames++;

            if (this.control.isFrameDrawn()) {
                this.drawnFrames++;
            }

            this.control.endFrame();
        }

        /**
         * Updates the replay player of the played session, or its pacer if the session is no replay.
         */
        private void update(@NotNull GameSession playing) {
            SimulationPacer current = this.pacer;

            if (playing.getDriver() instanceof ReplayPlayer player) {
                player.update(FRAME_MILLIS);
            } else if (current != null) {
                current.update(FRAME_MILLIS, playing::runTick);
            }
        }

        private @NotNull SimulationAdvance advance(int ticks) {
            return this.advance(new SimulationAdvance.Builder(ticks).build());
        }

        /**
         * Starts an advance and runs frames until it is done.
         */
        private @NotNull SimulationAdvance advance(@NotNull SimulationAdvance advance) {
            this.control.advance(advance);

            while (!advance.isDone()) {
                this.runFrame();
            }

            return advance;
        }
    }

    /**
     * Records the ticks and the end reasons that a stage reports.
     */
    private static final class StageLog implements GameStageListener {
        private final @NotNull List<@NotNull Integer> ticks;
        private final @NotNull List<@NotNull String> ends;

        private StageLog() {
            this.ticks = new ArrayList<>();
            this.ends  = new ArrayList<>();
        }

        @Override
        public void onTick(int tick) {
            this.ticks.add(tick);
        }

        @Override
        public void onEnded(@NotNull SimulationEnd end) {
            this.ends.add(end.getReason());
        }
    }

    /**
     * Contributes to the state hash but writes no snapshot, so its game cannot snapshot.
     */
    private static final class UnsavedSystem implements GameSystem, StateHashContributor {
        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(1);
        }
    }

    /**
     * Runs a tick of a simulation at each call.
     */
    private static final class OpenDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private OpenDriver(@NotNull Simulation simulation) {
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
     * Runs a tick of a simulation while {@link #available} is {@code true}. The number of ticks that the game ran can differ from that of the
     * simulation, as while a rollback runs earlier ticks again.
     */
    private static final class NetworkDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private boolean available;
        private int repeatedTicks;

        private NetworkDriver() {
            this.simulation = new Simulation(createGame());

            this.available     = true;
            this.repeatedTicks = 0;
        }

        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        @Override
        public int getPresentTick() {
            return this.simulation.getTick() + this.repeatedTicks;
        }

        /**
         * Runs a repeated tick, which is no new one, or a new tick if it is available.
         */
        @Override
        public boolean runTick() {
            if (this.repeatedTicks > 0) {
                this.repeatedTicks--;

                this.simulation.tick();

                return false;
            }

            if (this.available) {
                this.simulation.tick();
            }

            return this.available;
        }
    }

    private static @NotNull Game createGame() {
        return createGame(new GameDefinition.Builder().build());
    }

    private static @NotNull Game createGame(@NotNull GameDefinition definition) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(definition, setup);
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

    private static @NotNull GameSession createNetwork(@NotNull SimulationDriver driver) {
        Game game = driver.getSimulation().getGame();

        return SessionFactory.createNetwork(new DirectWorkService().getRoot(), driver, createCommands(), game.getPlayer(0), new LocalInputs(), null,
                                            new NetworkEvents());
    }

    /**
     * Creates a replay session of a game without commands that seeks back by a restart.
     */
    private static @NotNull GameSession createReplay() throws IOException {
        GameDefinition definition = new GameDefinition.Builder().useSystem(KEY, context -> new UnsavedSystem()).build();
        ReplayStart.Factory starts = () -> new ReplayStart(new Simulation(createGame(definition)), TickInputs.NONE, ReplayEnd.atTick(REPLAY_TICKS));
        ReplayPlayer player = new ReplayPlayer(starts, ReplayPlayer.PauseMode.NO_TICKS, REPLAY_TICKS);

        return SessionFactory.createReplay(new DirectWorkService().getRoot(), player, createCommands());
    }

    private static @NotNull SimulationPacer createPacer() {
        return new SimulationPacer(TickRate.ofMillis(TICK_MILLIS));
    }

    /**
     * Creates a frame loop with a new held local game and runs one frame.
     */
    private static @NotNull FrameLoop startLocal(@NotNull SimulationPacer pacer) {
        FrameLoop loop = new FrameLoop();

        loop.play(createLocal(), pacer);
        loop.runFrame();

        return loop;
    }

    private static void decide(@NotNull GameSession session, @NotNull PlayerOutcome outcome) {
        session.getGame().getOutcome().decide(session.getGame().getPlayer(0), outcome);
    }

    @Test
    void advance_should_run_the_ticks_and_leave_the_game_held() {
        FrameLoop loop = startLocal(createPacer());
        StageLog log = new StageLog();

        loop.stage.addListener(log);

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertEquals(0, loop.stage.getTick());

        int drawnBefore = loop.drawnFrames;
        int framesBefore = loop.frames;
        SimulationAdvance advance = loop.advance(TICKS);

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(TICKS, advance.getTicksRun());
        Assertions.assertEquals(TICKS, loop.stage.getTick());
        Assertions.assertEquals(List.of(1, 2, 3, 4, 5), log.ticks);
        Assertions.assertEquals(TICKS, loop.frames - framesBefore, "one frame runs one tick");
        Assertions.assertEquals(1, loop.drawnFrames - drawnBefore, "only the last frame of the advance is drawn");
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertNull(loop.control.findAdvance());

        loop.runFrame();

        Assertions.assertEquals(TICKS, loop.stage.getTick());
        Assertions.assertEquals(CLOCK_START + TICKS * TICK_MILLIS, loop.time, "the client time does not change while the game is held");
        Assertions.assertThrows(IllegalStateException.class, () -> loop.control.advance(advance), "an advance can be used once");
    }

    @Test
    void restore_state_should_bring_the_held_game_back_and_keep_the_client_time() {
        FrameLoop loop = startLocal(createPacer());

        loop.advance(TICKS);

        SimulationState state = loop.control.saveState();

        loop.advance(TICKS);
        loop.control.restoreState(state);

        Assertions.assertEquals(TICKS, loop.stage.getTick());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());

        loop.runFrame();

        Assertions.assertEquals(CLOCK_START + 2 * TICKS * TICK_MILLIS, loop.time);
        Assertions.assertEquals(TICKS, loop.advance(TICKS).getTicksRun());
        Assertions.assertEquals(2 * TICKS, loop.stage.getTick());

        loop.play(createLocal(), createPacer());

        Assertions.assertThrows(IllegalStateException.class, () -> loop.control.restoreState(state), "the state of another game");
        Assertions.assertEquals(0, loop.stage.getTick());
    }

    @Test
    void save_state_should_refuse_a_game_that_is_not_held_or_cannot_save_a_state() throws IOException {
        FrameLoop empty = new FrameLoop();
        FrameLoop running = startLocal(createPacer());
        FrameLoop ended = startLocal(createPacer());
        FrameLoop replay = new FrameLoop();
        FrameLoop open = new FrameLoop();

        running.control.resume();
        decide(Objects.requireNonNull(ended.session), PlayerOutcome.VICTORY);
        ended.runFrame();
        replay.play(createReplay(), createPacer());
        open.play(createNetwork(new NetworkDriver()), createPacer());

        for (FrameLoop loop : List.of(empty, running, ended, replay, open)) {
            Assertions.assertThrows(IllegalStateException.class, loop.control::saveState);
        }
    }

    @Test
    void advance_should_add_a_long_tick_in_several_frames_when_the_frame_time_is_limited() {
        FrameLoop loop = startLocal(new SimulationPacer(TickRate.ofMillis(LONG_TICK_MILLIS)));
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();
        List<Long> times = new ArrayList<>();
        List<Integer> ticks = new ArrayList<>();

        loop.control.setMaximumFrameTime(MAXIMUM_FRAME_MILLIS);
        loop.control.advance(advance);

        while (!advance.isDone()) {
            loop.runFrame();
            times.add(loop.time - CLOCK_START);
            ticks.add(loop.stage.getTick());
        }

        Assertions.assertEquals(List.of(42L, 84L, 100L), times);
        Assertions.assertEquals(List.of(0, 0, 1), ticks, "the tick runs in the last frame");
        Assertions.assertThrows(IllegalArgumentException.class, () -> loop.control.setMaximumFrameTime(-1));
        Assertions.assertEquals(MAXIMUM_FRAME_MILLIS, loop.control.getMaximumFrameTime());

        int framesBefore = loop.frames;

        loop.control.setMaximumFrameTime(SimulationControl.NO_FRAME_TIME_LIMIT);

        Assertions.assertEquals(SimulationControl.NO_FRAME_TIME_LIMIT, loop.control.getMaximumFrameTime());

        loop.advance(TICKS);

        Assertions.assertEquals(TICKS, loop.frames - framesBefore, "one frame adds the whole length of a tick");
        Assertions.assertEquals(CLOCK_START + (TICKS + 1) * LONG_TICK_MILLIS, loop.time);
    }

    @Test
    void advance_should_add_the_client_time_of_the_game_when_the_ticks_are_untimed() {
        for (long clientMillis : new long[]{0L, UNTIMED_TICK_MILLIS}) {
            SimulationPacer pacer = createPacer();

            pacer.setUntimedTicks(new UntimedTicks() {
                @Override
                public boolean isNextTickUntimed() {
                    return true;
                }

                @Override
                public int getTicksPerUpdate() {
                    return 1;
                }

                @Override
                public long getClientMicroseconds() {
                    return TimeUnit.MILLISECONDS.toMicros(clientMillis);
                }
            });

            FrameLoop loop = startLocal(pacer);
            SimulationAdvance advance = loop.advance(TICKS);

            Assertions.assertEquals(TICKS, advance.getTicksRun());
            Assertions.assertEquals(CLOCK_START + TICKS * clientMillis, loop.time);
        }
    }

    @Test
    void advance_should_keep_the_fractions_of_the_tick_lengths() {
        FrameLoop loop = startLocal(new SimulationPacer(TickRate.ofTicksPerSecond(FILM_TICKS_PER_SECOND)));
        int framesBefore = loop.frames;

        loop.advance(FILM_TICKS_PER_SECOND);

        Assertions.assertEquals(CLOCK_START + SECOND_MILLIS, loop.time);
        Assertions.assertEquals(FILM_TICKS_PER_SECOND, loop.frames - framesBefore);
    }

    @Test
    void advance_should_stop_when_until_is_true() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(TICKS).setUntil(() -> loop.stage.getTick() == 2).build());

        Assertions.assertEquals(SimulationAdvance.Stop.UNTIL, advance.findStop());
        Assertions.assertEquals(2, advance.getTicksRun());
    }

    @Test
    void advance_should_stop_with_the_failure_when_until_throws() {
        FrameLoop loop = startLocal(createPacer());
        RuntimeException failure = Exceptions.newIllegalStateException("The condition fails.");
        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(TICKS).setUntil(() -> {
            throw failure;
        }).build());

        Assertions.assertEquals(SimulationAdvance.Stop.ERROR, advance.findStop());
        Assertions.assertSame(failure, advance.findFailure());
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
    }

    @Test
    void advance_should_stop_as_blocked_without_more_time_when_the_tick_does_not_run() {
        SimulationPacer pacer = createPacer();
        FrameLoop loop = startLocal(pacer);

        pacer.setPaused(true);

        SimulationAdvance paused = loop.advance(TICKS);

        Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, paused.findStop());
        Assertions.assertEquals(0, paused.getTicksRun());
        Assertions.assertEquals(CLOCK_START + TICK_MILLIS, loop.time);

        SimulationAdvance skipped = new SimulationAdvance.Builder(1).build();

        loop.control.advance(skipped);
        loop.runFrame(() -> {
        });

        Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, skipped.findStop(), "the pacer was not updated");
        Assertions.assertEquals(CLOCK_START + 2 * TICK_MILLIS, loop.time, "a new advance adds the tick length again");

        pacer.setPaused(false);
        loop.runFrame();

        Assertions.assertEquals(0, loop.stage.getTick(), "the granted tick was revoked");
        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, loop.advance(1).findStop());
    }

    @Test
    void a_tick_that_ran_counts_regardless_of_its_return_value() {
        SimulationPacer pacer = createPacer();
        FrameLoop loop = startLocal(pacer);
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.control.advance(advance);
        loop.runFrame(() -> pacer.update(0, () -> {
            GameSession session = loop.stage.findSession();

            return session != null && !session.runTick();
        }));

        Assertions.assertTrue(pacer.isTickRequested());
        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun());
    }

    @Test
    void advance_should_stop_at_the_time_limit() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(Integer.MAX_VALUE).setTimeLimit(3 * FRAME_MILLIS).build());

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, advance.findStop());
        Assertions.assertEquals(3, advance.getTicksRun());

        FrameLoop loading = new FrameLoop();
        SimulationAdvance pending = loading.advance(new SimulationAdvance.Builder(1).setTimeLimit(FRAME_MILLIS).build());

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, pending.findStop(), "the time limit counts while no game is shown");
    }

    @Test
    void a_started_tick_runs_before_the_time_limit_stops_the_advance() {
        FrameLoop loop = startLocal(new SimulationPacer(TickRate.ofMillis(LONG_TICK_MILLIS)));

        loop.control.setMaximumFrameTime(MAXIMUM_FRAME_MILLIS);

        SimulationAdvance advance = loop.advance(new SimulationAdvance.Builder(TICKS).setTimeLimit(1).build());

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(CLOCK_START + LONG_TICK_MILLIS, loop.time);
    }

    @Test
    void hold_should_cancel_the_advance() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        loop.control.advance(advance);
        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.ADVANCING, loop.control.getState());
        Assertions.assertThrows(IllegalStateException.class, () -> loop.control.advance(new SimulationAdvance.Builder(1).build()));

        loop.control.hold();

        Assertions.assertEquals(SimulationAdvance.Stop.CANCELLED, advance.findStop());
        Assertions.assertFalse(advance.isDone(), "the advance is done at the end of the next frame");

        int drawnBefore = loop.drawnFrames;

        loop.runFrame();

        Assertions.assertTrue(advance.isDone());
        Assertions.assertEquals(1, loop.drawnFrames - drawnBefore);
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(1, loop.stage.getTick());
    }

    @Test
    void advance_should_start_at_the_same_client_time_after_any_number_of_loading_frames() {
        for (int loadingFrames : new int[]{1, LOADING_FRAMES}) {
            FrameLoop loop = new FrameLoop();
            SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

            loop.control.advance(advance);

            for (int frame = 0; frame < loadingFrames; frame++) {
                loop.runFrame();
            }

            Assertions.assertEquals(SimulationControl.State.LOADING, loop.control.getState());
            Assertions.assertEquals(loop.hostTime, loop.time, "the client time follows the host time while no game is shown");
            Assertions.assertEquals(loadingFrames, loop.drawnFrames);

            loop.play(createLocal(), createPacer());

            for (int frame = 0; frame < loadingFrames; frame++) {
                loop.runFrame(() -> {
                });
            }

            Assertions.assertEquals(CLOCK_START, loop.time, "the client time does not change before the first update of the pacer");
            Assertions.assertEquals(2 * loadingFrames, loop.drawnFrames);
            Assertions.assertNull(advance.findStop());

            loop.runFrame();

            Assertions.assertEquals(CLOCK_START, loop.time);
            Assertions.assertEquals(2 * loadingFrames + 1, loop.drawnFrames);

            loop.runFrame();

            Assertions.assertTrue(advance.isDone());
            Assertions.assertEquals(CLOCK_START + TICK_MILLIS, loop.time);
        }
    }

    @Test
    void resume_should_keep_the_client_time_continuous() {
        SimulationPacer pacer = createPacer();
        FrameLoop loop = startLocal(pacer);
        long heldTime = loop.time;

        for (int frame = 0; frame < LOADING_FRAMES; frame++) {
            loop.runFrame();
        }

        loop.control.resume();

        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());
        Assertions.assertFalse(loop.control.isTimeHeld());
        Assertions.assertThrows(IllegalStateException.class, () -> loop.control.advance(new SimulationAdvance.Builder(1).build()));

        for (int frame = 1; frame <= LOADING_FRAMES; frame++) {
            loop.runFrame();

            Assertions.assertEquals(heldTime + frame * FRAME_MILLIS, loop.time);
        }

        int ran = loop.stage.getTick();
        long runningTime = loop.time;

        Assertions.assertEquals(LOADING_FRAMES * FRAME_MILLIS / TICK_MILLIS, ran);

        loop.control.hold();
        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertEquals(runningTime, loop.time);
        Assertions.assertEquals(ran, loop.stage.getTick());

        loop.control.resume();
        loop.runFrame();
        loop.control.hold();
        pacer.setPaused(true);

        SimulationAdvance blocked = new SimulationAdvance.Builder(1).build();

        loop.control.advance(blocked);
        loop.runFrame(() -> {
        });

        Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, blocked.findStop(), "the pacer was updated before the hold");
    }

    @Test
    void resume_should_leave_the_first_game_unheld_when_called_before_it_is_shown() {
        FrameLoop loop = new FrameLoop();

        loop.control.resume();
        loop.play(createLocal(), createPacer());
        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());
        Assertions.assertEquals(loop.hostTime, loop.time);
    }

    @Test
    void the_game_is_held_and_the_advance_stopped_when_a_later_listener_is_called() {
        FrameLoop loop = new FrameLoop();
        SimulationPacer pacer = createPacer();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();
        List<SimulationControl.State> states = new ArrayList<>();

        loop.stage.addListener(new GameStageListener() {
            @Override
            public void onShown(@NotNull GameSession session, @NotNull SimulationPacer shownPacer) {
                Assertions.assertTrue(shownPacer.isHeld());
                Assertions.assertTrue(loop.control.isTimeHeld());

                states.add(loop.control.getState());
            }

            @Override
            public void onEnded(@NotNull SimulationEnd end) {
                Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
                Assertions.assertEquals(1, advance.getTicksRun());
                Assertions.assertTrue(loop.control.isTimeHeld());

                states.add(loop.control.getState());
            }

            @Override
            public void onLeft() {
                Assertions.assertFalse(pacer.isHeld());
                Assertions.assertFalse(loop.control.isTimeHeld());

                states.add(loop.control.getState());
            }
        });

        GameSession session = createLocal();

        loop.play(session, pacer);
        loop.runFrame();
        loop.control.advance(advance);
        loop.runFrame(() -> {
            loop.update(session);
            loop.stage.leave();
        });

        Assertions.assertEquals(List.of(SimulationControl.State.HELD, SimulationControl.State.ENDED, SimulationControl.State.LOADING), states);
        Assertions.assertThrows(IllegalStateException.class, () -> {
            GameStage showing = new GameStage();

            showing.show(createLocal(), createPacer());

            new SimulationControl(showing);
        });
    }

    @Test
    void a_network_game_is_held_and_its_outcome_is_evaluated_when_it_is_left() {
        FrameLoop loop = new FrameLoop();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();
        SimulationPacer pacer = createPacer();
        GameSession session = createNetwork(new NetworkDriver());

        loop.control.advance(advance);
        loop.runFrame();
        loop.play(session, pacer);

        Assertions.assertTrue(pacer.isHeld());

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(TICKS, loop.stage.getTick());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertEquals(CLOCK_START + TICKS * TICK_MILLIS, loop.time);

        loop.control.resume();
        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());

        loop.control.hold();
        decide(session, PlayerOutcome.DEFEAT);
        loop.runFrame();

        Assertions.assertNull(loop.stage.findEnd());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());

        loop.stage.leave();

        SimulationEnd end = loop.stage.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, end.getReason());
        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());
        Assertions.assertFalse(loop.control.isTimeHeld());
    }

    @Test
    void advance_should_wait_without_more_time_when_a_tick_of_a_network_game_does_not_run() {
        FrameLoop loop = new FrameLoop();
        NetworkDriver driver = new NetworkDriver();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        loop.play(createNetwork(driver), createPacer());
        loop.runFrame();
        loop.control.advance(advance);
        loop.runFrame();

        Assertions.assertFalse(loop.control.isTickDelayed());

        driver.available = false;

        for (int frame = 0; frame < WAITING_FRAMES; frame++) {
            loop.runFrame();
        }

        Assertions.assertNull(advance.findStop());
        Assertions.assertTrue(loop.control.isTickDelayed());
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(SimulationControl.State.ADVANCING, loop.control.getState());
        Assertions.assertEquals(CLOCK_START + 2 * TICK_MILLIS, loop.time, "the length of the tick is added once");

        driver.available = true;

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(TICKS, loop.stage.getTick());
        Assertions.assertEquals(CLOCK_START + TICKS * TICK_MILLIS, loop.time);
    }

    @Test
    void the_frames_of_a_delayed_tick_are_drawn_at_an_interval() {
        FrameLoop loop = new FrameLoop();
        NetworkDriver driver = new NetworkDriver();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        loop.play(createNetwork(driver), createPacer());
        loop.runFrame();
        loop.control.advance(advance);

        int drawnBefore = loop.drawnFrames;

        // The turns of the other participants arrive after a short delay of each tick.
        for (int tick = 1; tick < TICKS; tick++) {
            driver.available = false;

            for (int frame = 0; frame < WAITING_FRAMES; frame++) {
                loop.runFrame();
            }

            driver.available = true;

            loop.runFrame();
        }

        Assertions.assertEquals(TICKS - 1, advance.getTicksRun());
        Assertions.assertEquals(drawnBefore, loop.drawnFrames, "a short delay draws no frame");

        driver.available = false;

        for (int draw = 1; draw <= DELAY_DRAWS; draw++) {
            for (int frame = 0; frame < DELAY_DRAW_FRAMES; frame++) {
                loop.runFrame();
            }

            Assertions.assertEquals(drawnBefore + draw - 1, loop.drawnFrames);

            loop.runFrame();

            Assertions.assertEquals(drawnBefore + draw, loop.drawnFrames, "one frame of each interval is drawn");
        }

        Assertions.assertNull(advance.findStop());

        driver.available = true;

        loop.runFrame();

        Assertions.assertTrue(advance.isDone());
        Assertions.assertEquals(drawnBefore + DELAY_DRAWS + 1, loop.drawnFrames, "the last frame of the advance is drawn");
    }

    @Test
    void the_wait_for_a_tick_of_a_network_game_ends_at_the_time_limit_and_when_the_game_is_held() {
        FrameLoop loop = new FrameLoop();
        NetworkDriver driver = new NetworkDriver();

        driver.available = false;

        loop.play(createNetwork(driver), createPacer());
        loop.runFrame();

        SimulationAdvance limited = loop.advance(new SimulationAdvance.Builder(TICKS).setTimeLimit(WAITING_FRAMES * FRAME_MILLIS).build());

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, limited.findStop());
        Assertions.assertEquals(0, limited.getTicksRun());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());

        SimulationAdvance cancelled = new SimulationAdvance.Builder(TICKS).build();

        loop.control.advance(cancelled);
        loop.runFrame();
        loop.control.hold();

        driver.available = true;

        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.Stop.CANCELLED, cancelled.findStop());
        Assertions.assertEquals(0, loop.stage.getTick(), "the tick is not granted after the advance stopped");
    }

    @Test
    void a_tick_that_a_network_game_runs_again_does_not_count() {
        FrameLoop loop = new FrameLoop();
        NetworkDriver driver = new NetworkDriver();

        driver.repeatedTicks = 2;

        loop.play(createNetwork(driver), createPacer());
        loop.runFrame();

        int framesBefore = loop.frames;
        SimulationAdvance advance = loop.advance(1);

        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(3, loop.frames - framesBefore, "two frames run repeated ticks");
        Assertions.assertEquals(3, driver.getPresentTick());
    }

    @Test
    void the_end_of_a_decided_game_stops_the_advance_and_the_client_time() {
        FrameLoop loop = startLocal(createPacer());
        StageLog log = new StageLog();
        GameSession session = loop.stage.findSession();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).setUntil(() -> true).build();

        Assertions.assertNotNull(session);

        loop.stage.addListener(log);
        loop.control.advance(advance);
        loop.runFrame(() -> {
            loop.update(session);
            decide(session, PlayerOutcome.DRAW);
        });

        SimulationEnd end = loop.stage.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, end.getReason());
        Assertions.assertEquals(Map.of(SimulationEnd.RESULT_DETAIL, "draw"), end.getDetails());
        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop(), "ENDED has precedence over UNTIL");
        Assertions.assertEquals(1, advance.getTicksRun());

        loop.runFrame();

        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());
        Assertions.assertEquals(CLOCK_START + TICK_MILLIS, loop.time);

        SimulationAdvance late = loop.advance(1);

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, late.findStop());
        Assertions.assertEquals(0, late.getTicksRun());

        loop.control.resume();
        loop.runFrame();

        Assertions.assertEquals(CLOCK_START + TICK_MILLIS + FRAME_MILLIS, loop.time, "the client time follows the host time after resume");
        Assertions.assertEquals(1, loop.stage.getTick(), "resume runs no tick of an ended game");
        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());

        loop.stage.leave();

        Assertions.assertSame(end, loop.stage.findEnd());
        Assertions.assertFalse(loop.control.isTimeHeld());
        Assertions.assertEquals(1, loop.stage.getTick());
        Assertions.assertEquals(List.of(SimulationEnd.OUTCOME_REASON), log.ends);
    }

    @Test
    void leave_should_find_the_end_and_count_the_tick_of_the_update_it_is_called_in() {
        for (boolean decided : new boolean[]{true, false}) {
            FrameLoop loop = startLocal(createPacer());
            GameSession session = loop.stage.findSession();
            SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

            Assertions.assertNotNull(session);

            loop.control.advance(advance);
            loop.runFrame(() -> {
                loop.update(session);

                if (decided) {
                    decide(session, PlayerOutcome.VICTORY);
                }

                loop.stage.leave();
            });

            SimulationEnd end = loop.stage.findEnd();

            Assertions.assertNotNull(end);
            Assertions.assertEquals(decided ? SimulationEnd.OUTCOME_REASON : SimulationEnd.LEFT_REASON, end.getReason());
            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
            Assertions.assertEquals(1, advance.getTicksRun());
            Assertions.assertTrue(advance.isDone());
            Assertions.assertNull(loop.stage.findSession());
            Assertions.assertEquals(1, loop.stage.getTick());
            Assertions.assertEquals(decided ? SimulationControl.State.ENDED : SimulationControl.State.LOADING, loop.control.getState());

            long leftTime = loop.time;

            loop.session = null;

            loop.runFrame();

            Assertions.assertEquals(leftTime + FRAME_MILLIS, loop.time, "the client time follows the host time after the game is left");
        }
    }

    @Test
    void an_advance_after_a_left_game_is_pending_until_the_next_game_is_shown() {
        FrameLoop loop = startLocal(createPacer());
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.stage.leave();

        loop.session = null;

        loop.control.advance(advance);
        loop.runFrame();

        SimulationEnd end = loop.stage.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.LEFT_REASON, end.getReason());
        Assertions.assertNull(advance.findStop());
        Assertions.assertEquals(SimulationControl.State.LOADING, loop.control.getState());

        loop.play(createLocal(), createPacer());

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
        Assertions.assertNull(loop.stage.findEnd());
        Assertions.assertEquals(2 * CLOCK_START + TICK_MILLIS, loop.time);
    }

    @Test
    void resume_should_leave_the_next_game_unheld_when_the_last_game_was_left() {
        FrameLoop loop = startLocal(createPacer());

        loop.stage.leave();
        loop.control.resume();
        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(SimulationControl.State.RUNNING, loop.control.getState());

        loop.stage.leave();
        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState(), "resume applies to one game");
    }

    @Test
    void an_advance_after_an_ended_game_was_left_stops_without_a_tick() {
        FrameLoop loop = startLocal(createPacer());
        GameSession session = loop.stage.findSession();

        Assertions.assertNotNull(session);

        decide(session, PlayerOutcome.VICTORY);
        loop.stage.leave();

        loop.session = null;

        loop.control.resume();

        SimulationAdvance advance = loop.advance(TICKS);

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
        Assertions.assertEquals(0, advance.getTicksRun());

        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());
    }

    @Test
    void the_first_end_of_a_shown_game_is_kept() {
        FrameLoop loop = startLocal(createPacer());
        StageLog log = new StageLog();
        SimulationEnd own = new SimulationEnd.Builder("own").setMessage("The game ends itself.").addDetail("code", 1).build();
        SimulationEnd unloadable = new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build();
        GameSession session = loop.stage.findSession();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        Assertions.assertNotNull(session);

        session.getSimulation().addTickListener((game, tick) -> loop.stage.end(own));
        loop.stage.addListener(log);
        loop.advance(advance);

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun(), "the tick during which end is called counts");

        decide(session, PlayerOutcome.VICTORY);
        loop.runFrame();
        loop.stage.end(unloadable);
        loop.stage.leave();

        Assertions.assertSame(own, loop.stage.findEnd());

        loop.stage.end(unloadable);

        Assertions.assertSame(unloadable, loop.stage.findEnd(), "an end replaces the stored one while no game is shown");
        Assertions.assertEquals(0, loop.stage.getTick());
        Assertions.assertEquals(List.of("own", SimulationEnd.ERROR_REASON), log.ends);
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SimulationEnd.Builder("own").addDetail("list", List.of()));
    }

    @Test
    void an_end_without_a_game_stops_a_pending_advance() {
        FrameLoop loop = new FrameLoop();
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.control.advance(advance);
        loop.runFrame();
        loop.stage.end(new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build());
        loop.runFrame();

        Assertions.assertTrue(advance.isDone());
        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());
        Assertions.assertEquals(loop.hostTime, loop.time, "the client time follows the host time while no game is shown");
    }

    @Test
    void fail_opening_should_replace_the_end_of_a_game_that_was_shown_and_left() {
        FrameLoop loop = startLocal(createPacer());
        StageLog log = new StageLog();
        SimulationEnd failure = SimulationEnd.ofFailure(Exceptions.newIllegalStateException("The scene fails."));
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.stage.addListener(log);
        loop.stage.leave();
        loop.control.advance(advance);
        loop.stage.beginOpening();
        loop.play(createLocal(), createPacer());
        loop.stage.leave();

        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON), log.ends, "the end of the game before the opening is reported at once");
        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());

        loop.stage.failOpening(failure);
        loop.stage.endOpening();

        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON, SimulationEnd.ERROR_REASON), log.ends);
        Assertions.assertSame(failure, loop.stage.findEnd());
        Assertions.assertEquals(SimulationControl.State.ENDED, loop.control.getState());
    }

    @Test
    void fail_opening_should_end_the_shown_game_of_the_scene_or_the_game_that_did_not_start() {
        FrameLoop loop = new FrameLoop();
        StageLog log = new StageLog();
        SimulationEnd failure = new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build();

        loop.stage.addListener(log);
        loop.stage.beginOpening();
        loop.stage.failOpening(failure);

        Assertions.assertEquals(List.of(SimulationEnd.ERROR_REASON), log.ends, "the game did not start");

        loop.stage.beginOpening();
        loop.play(createLocal(), createPacer());
        loop.stage.failOpening(failure);

        Assertions.assertEquals(List.of(SimulationEnd.ERROR_REASON, SimulationEnd.ERROR_REASON), log.ends);
        Assertions.assertNull(loop.stage.findSession(), "the game of the scene is left");
        Assertions.assertFalse(loop.control.isTimeHeld());
    }

    @Test
    void fail_opening_should_keep_the_game_shown_before_and_another_end_of_the_scene() {
        FrameLoop loop = startLocal(createPacer());
        StageLog log = new StageLog();
        GameSession before = loop.stage.findSession();
        GameSession decided = createLocal();
        SimulationEnd failure = new SimulationEnd.Builder(SimulationEnd.ERROR_REASON).build();

        loop.stage.addListener(log);
        loop.stage.beginOpening();
        loop.stage.failOpening(failure);

        Assertions.assertSame(before, loop.stage.findSession());
        Assertions.assertNull(loop.stage.findEnd());
        Assertions.assertEquals(List.of(), log.ends);

        loop.stage.beginOpening();
        loop.play(decided, createPacer());
        decide(decided, PlayerOutcome.VICTORY);
        loop.stage.leave();
        loop.stage.failOpening(failure);

        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON, SimulationEnd.OUTCOME_REASON), log.ends);
    }

    @Test
    void end_opening_should_report_the_end_of_a_game_that_was_shown_and_left_once() {
        FrameLoop loop = new FrameLoop();
        StageLog log = new StageLog();

        loop.stage.addListener(log);
        loop.stage.beginOpening();
        loop.play(createLocal(), createPacer());
        loop.stage.leave();

        Assertions.assertEquals(List.of(), log.ends);

        loop.stage.endOpening();
        loop.stage.endOpening();

        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON), log.ends);

        loop.stage.beginOpening();
        loop.play(createLocal(), createPacer());
        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON, SimulationEnd.LEFT_REASON), log.ends, "another shown game reports the end");

        loop.stage.endOpening();
        loop.stage.leave();

        Assertions.assertEquals(3, log.ends.size(), "after the opening the end is reported at once");
    }

    @Test
    void a_failed_tick_ends_the_game_with_an_error() {
        Game game = createGame();
        TickInputs failing = (inputGame, tick, sink) -> {
            throw Exceptions.newIllegalStateException("The commands of tick {0} fail.", tick);
        };
        GameSession session = SessionFactory.createLocal(new DirectWorkService().getRoot(), new OpenDriver(new Simulation(game, failing)),
                                                         createCommands(), game.getPlayer(0), new LocalInputs());
        FrameLoop loop = new FrameLoop();
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.play(session, createPacer());
        loop.runFrame();
        loop.control.advance(advance);
        loop.runFrame(() -> Assertions.assertThrows(IllegalStateException.class, () -> loop.update(session)));

        SimulationEnd end = loop.stage.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.ERROR_REASON, end.getReason());
        Assertions.assertEquals("The commands of tick 0 fail.", end.getMessage());
        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
    }

    @Test
    void a_stalled_tick_ends_the_game_with_its_time_limit() {
        Game game = createGame();
        TickInputs stalling = (inputGame, tick, sink) -> {
            TickRunner runner = inputGame.getTickRunner();

            Assertions.assertTrue(runner.requestStop(tick, TICK_TIME_LIMIT));

            throw StalledTickException.create(runner);
        };
        GameSession session = SessionFactory.createLocal(new DirectWorkService().getRoot(), new OpenDriver(new Simulation(game, stalling)),
                                                         createCommands(), game.getPlayer(0), new LocalInputs());
        FrameLoop loop = new FrameLoop();

        loop.play(session, createPacer());
        loop.runFrame();
        loop.control.advance(new SimulationAdvance.Builder(1).setTickTimeLimit(TICK_TIME_LIMIT).build());
        loop.runFrame(() -> Assertions.assertThrows(StalledTickException.class, () -> loop.update(session)));

        SimulationEnd end = loop.stage.findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.STALLED_REASON, end.getReason());
        Assertions.assertEquals(Map.of(SimulationEnd.MILLIS_DETAIL, TICK_TIME_LIMIT), end.getDetails());
    }

    @Test
    void the_ticks_have_the_time_limit_of_their_advance_or_the_default() {
        FrameLoop loop = new FrameLoop();
        SimulationControl control = loop.control;

        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.NO_TIME_LIMIT, control.getTickTimeLimit(), "no game is shown");

        loop.play(createLocal(), createPacer());

        Assertions.assertEquals(SimulationAdvance.DEFAULT_TICK_TIME_LIMIT, control.getTickTimeLimit());

        control.advance(new SimulationAdvance.Builder(TICKS).setTickTimeLimit(TICK_TIME_LIMIT).build());
        loop.runFrame();

        Assertions.assertEquals(TICK_TIME_LIMIT, control.getTickTimeLimit());

        control.hold();
        loop.runFrame();
        control.advance(new SimulationAdvance.Builder(TICKS).setTickTimeLimit(SimulationAdvance.NO_TIME_LIMIT).build());
        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.NO_TIME_LIMIT, control.getTickTimeLimit());

        control.resume();
        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.DEFAULT_TICK_TIME_LIMIT, control.getTickTimeLimit());

        loop.stage.leave();

        Assertions.assertEquals(SimulationAdvance.NO_TIME_LIMIT, control.getTickTimeLimit());
    }

    @Test
    void the_ticks_of_a_network_game_have_a_time_limit() {
        FrameLoop loop = new FrameLoop();

        loop.play(createNetwork(new NetworkDriver()), createPacer());
        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.DEFAULT_TICK_TIME_LIMIT, loop.control.getTickTimeLimit());
    }

    @Test
    void the_next_game_is_held_at_the_next_start_time() {
        SimulationPacer firstPacer = createPacer();
        SimulationPacer secondPacer = createPacer();
        FrameLoop loop = startLocal(firstPacer);
        StageLog log = new StageLog();

        loop.stage.addListener(log);
        loop.control.resume();
        loop.runFrame();
        loop.play(createLocal(), secondPacer);

        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON), log.ends, "show leaves the previously shown game");
        Assertions.assertNull(loop.stage.findEnd());
        Assertions.assertFalse(firstPacer.isHeld());
        Assertions.assertTrue(secondPacer.isHeld());
        Assertions.assertEquals(SimulationControl.State.HELD, loop.control.getState());

        loop.runFrame();

        Assertions.assertEquals(2 * CLOCK_START, loop.time);
    }

    @Test
    void show_should_only_replace_the_session_and_the_pacer_when_the_driver_is_the_same() {
        OpenDriver driver = new OpenDriver(new Simulation(createGame()));
        CommandRegistry<CommandType<?>> commands = createCommands();
        SimulationPacer firstPacer = createPacer();
        SimulationPacer secondPacer = createPacer();
        FrameLoop loop = new FrameLoop();
        StageLog log = new StageLog();
        SimulationAdvance advance = new SimulationAdvance.Builder(TICKS).build();

        loop.stage.addListener(log);
        loop.play(SessionFactory.createReplay(new DirectWorkService().getRoot(), driver, commands), firstPacer);
        loop.runFrame();
        loop.control.advance(advance);
        loop.runFrame();
        loop.play(SessionFactory.createReplay(new DirectWorkService().getRoot(), driver, commands), secondPacer);

        Assertions.assertFalse(firstPacer.isHeld());
        Assertions.assertTrue(secondPacer.isHeld());

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(TICKS, loop.stage.getTick());
        Assertions.assertEquals(CLOCK_START + TICKS * TICK_MILLIS, loop.time);
        Assertions.assertEquals(List.of(1, 2, 3, 4, 5), log.ticks, "each tick is reported once");
        Assertions.assertEquals(List.of(), log.ends);
    }

    @Test
    void the_ticks_of_a_replay_are_reported_after_a_seek_and_a_restart() throws IOException {
        GameSession session = createReplay();
        ReplayPlayer player = (ReplayPlayer) session.getDriver();
        FrameLoop loop = new FrameLoop();
        StageLog log = new StageLog();

        player.setSeekBudget(0);
        loop.play(session, player.getPacer());
        loop.runFrame();
        player.requestSeek(SEEK_TICK);

        long heldTime = loop.time;
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.control.advance(advance);

        while (player.isSeeking()) {
            loop.runFrame();

            Assertions.assertEquals(heldTime, loop.time, "the client time does not change during the seek");
            Assertions.assertNull(advance.findStop());
        }

        while (!advance.isDone()) {
            loop.runFrame();
        }

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun(), "the ticks of the seek do not count");
        Assertions.assertEquals(SEEK_TICK + 1, loop.stage.getTick());

        Simulation previous = session.getSimulation();

        player.seek(0);
        loop.stage.addListener(log);

        Assertions.assertNotSame(previous, session.getSimulation());

        SimulationAdvance rest = loop.advance(REPLAY_TICKS + 1);
        SimulationEnd end = loop.stage.findEnd();

        Assertions.assertEquals(SimulationAdvance.Stop.ENDED, rest.findStop());
        Assertions.assertEquals(REPLAY_TICKS, rest.getTicksRun());
        Assertions.assertEquals(List.of(1, 2, 3, 4, 5, 6), log.ticks, "the ticks of the restarted simulation are reported");
        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.FINISHED_REASON, end.getReason());
    }

    @Test
    void advance_should_not_count_the_ticks_that_the_driver_runs_without_the_pacer() {
        OpenDriver driver = new OpenDriver(new Simulation(createGame()));
        FrameLoop loop = new FrameLoop();
        SimulationAdvance advance = new SimulationAdvance.Builder(1).build();

        loop.play(SessionFactory.createReplay(new DirectWorkService().getRoot(), driver, createCommands()), createPacer());
        loop.runFrame();
        loop.control.advance(advance);

        for (int frame = 0; frame < TICKS; frame++) {
            loop.runFrame(driver::runTick);
        }

        Assertions.assertNull(advance.findStop());
        Assertions.assertEquals(CLOCK_START + TICK_MILLIS, loop.time, "the tick length is added once");

        loop.runFrame();

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(1, advance.getTicksRun());
        Assertions.assertEquals(CLOCK_START + TICK_MILLIS, loop.time);
    }
}

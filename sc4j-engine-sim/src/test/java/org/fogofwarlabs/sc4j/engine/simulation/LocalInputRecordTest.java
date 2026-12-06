package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the per-tick local inputs on the headless skirmish game: a first run records the values the client supplied, a run again after a restore
 * reads the values of the first run whatever the client supplies, the live values of the restore enter the next first run, a course drop makes
 * the dropped ticks first runs again, and a confirm drops the frames below it while the later ones still decode.
 */
final class LocalInputRecordTest {
    private static final int TICK_COUNT = 6;
    private static final int FIRST_POINTER = 100;
    private static final int LIVE_POINTER = 900;
    private static final int OTHER_POINTER = 500;
    private static final int KEY_STATE = 3;
    private static final int CONFIRMED_TICKS = 4;
    private static final int DROP_TICK = 2;
    private static final int CONFIRM_ROUNDS = 5;

    private static final @NotNull SystemKey<PointerSystem> KEY = SystemKey.of("pointer", PointerSystem.class);

    /**
     * Holds a pointer position and a key state that the client supplies before every tick, the simulation reads and may write.
     */
    private static final class PointerSystem implements GameSystem, LocalInputSource {
        int pointer;
        int keyState;

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void captureLocalInputs(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.pointer);
            writer.writeInt(this.keyState);
        }

        @Override
        public void applyLocalInputs(@NotNull StateSnapshotReader reader) throws IOException {
            this.pointer  = reader.readInt();
            this.keyState = reader.readInt();
        }
    }

    /**
     * Notes the pointer each run of a tick read and whether the run was a run again, then writes the pointer as the simulation may.
     */
    private static final class PointerLog implements TickListener {
        private final @NotNull PointerSystem system;

        private final @NotNull List<@NotNull String> runs;

        private PointerLog(@NotNull PointerSystem system) {
            this.system = system;

            this.runs = new ArrayList<>();
        }

        @Override
        public void onTick(@NotNull Game game, int tick) {
            String kind = game.getLocalInputs().isRerun() ? "rerun" : "first";

            this.runs.add(kind + " " + tick + " " + this.system.pointer);
            this.system.pointer = -tick;
        }
    }

    private static @NotNull Game createGame() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        GameDefinition definition = scenario.createDefinition().useSystem(KEY, context -> new PointerSystem()).build();

        return Game.create(definition, scenario.createSetup(LockstepGameScenario.SEED));
    }

    /**
     * Runs ticks through a simulation, the client supplying the pointer of each tick before it.
     */
    private static void runTicks(@NotNull Simulation simulation, @NotNull PointerSystem system, int count, int pointer) {
        for (int index = 0; index < count; index++) {
            system.pointer = pointer + simulation.getTick();

            simulation.tick();
        }
    }

    @Test
    void first_run_records_the_live_values() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        PointerLog log = new PointerLog(system);
        LocalInputRecord record = game.getLocalInputs();

        simulation.addTickListener(log);
        system.keyState = KEY_STATE;
        runTicks(simulation, system, TICK_COUNT, FIRST_POINTER);

        Assertions.assertEquals(List.of(system), record.getSources());
        Assertions.assertEquals(TICK_COUNT, record.getFrontierTick());
        Assertions.assertEquals(TICK_COUNT, record.getFrameCount(), "no confirm dropped a frame");
        Assertions.assertTrue(record.getFrameBytes() > 0);
        Assertions.assertFalse(record.isRerun());
        Assertions.assertEquals("first 0 100", log.runs.getFirst());
        Assertions.assertEquals("first 5 105", log.runs.getLast());
        Assertions.assertThrows(IllegalStateException.class, () -> record.addSource(new PointerSystem()), "the sources are fixed once ticks ran");
    }

    @Test
    void rerun_applies_the_values_of_the_first_run() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        PointerLog log = new PointerLog(system);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        simulation.addTickListener(log);
        snapshot.capture(game);
        system.keyState = KEY_STATE;
        runTicks(simulation, system, TICK_COUNT, FIRST_POINTER);
        system.keyState = KEY_STATE + 1;
        simulation.restore(snapshot);
        log.runs.clear();
        runTicks(simulation, system, TICK_COUNT, OTHER_POINTER);

        Assertions.assertEquals(List.of("rerun 0 100", "rerun 1 101", "rerun 2 102", "rerun 3 103", "rerun 4 104", "rerun 5 105"), log.runs,
                                "a run again reads the values of the first run, not those the client supplies");
        Assertions.assertTrue(game.getLocalInputs().isRerun());
        Assertions.assertEquals(TICK_COUNT, game.getLocalInputs().getFrameCount());
    }

    @Test
    void restore_keeps_the_live_values_for_the_next_first_run() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        PointerLog log = new PointerLog(system);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        LocalInputRecord record = game.getLocalInputs();

        simulation.addTickListener(log);
        snapshot.capture(game);
        runTicks(simulation, system, TICK_COUNT, FIRST_POINTER);
        system.pointer  = LIVE_POINTER;
        system.keyState = KEY_STATE;
        simulation.restore(snapshot);

        Assertions.assertTrue(record.isLiveKept());

        simulation.tick();
        simulation.tick();
        simulation.restore(snapshot);
        log.runs.clear();

        for (int tick = 0; tick <= TICK_COUNT; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals("rerun 5 105", log.runs.get(TICK_COUNT - 1));
        Assertions.assertEquals("first 6 " + LIVE_POINTER, log.runs.getLast(), "a second restore keeps the values of the first one");
        Assertions.assertEquals(KEY_STATE, system.keyState);
        Assertions.assertFalse(record.isLiveKept(), "the first run took the kept values");
        Assertions.assertEquals(TICK_COUNT + 1, record.getFrontierTick());
    }

    @Test
    void course_drop_drops_the_frames_from_its_tick() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Timeline timeline = new Timeline(game);
        PointerLog log = new PointerLog(system);
        LocalInputRecord record = game.getLocalInputs();

        timeline.getSimulation().addTickListener(log);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            system.pointer = FIRST_POINTER + tick;

            timeline.advance(TickInputs.NONE);
        }

        system.pointer = LIVE_POINTER;
        timeline.rewind(DROP_TICK);
        timeline.truncate();

        Assertions.assertEquals(DROP_TICK, record.getFrontierTick());
        Assertions.assertEquals(DROP_TICK, record.getFrameCount(), "the frames from the dropped tick on are gone");

        log.runs.clear();
        timeline.advance(TickInputs.NONE);
        system.pointer = OTHER_POINTER;
        timeline.advance(TickInputs.NONE);

        Assertions.assertEquals(List.of("first 2 " + LIVE_POINTER, "first 3 " + OTHER_POINTER), log.runs, "the new course runs first runs");

        timeline.rewind(0);
        log.runs.clear();
        timeline.rewind(DROP_TICK + 2);

        Assertions.assertEquals(List.of("rerun 0 100", "rerun 1 101", "rerun 2 " + LIVE_POINTER, "rerun 3 " + OTHER_POINTER), log.runs,
                                "a run again reads the frames of the new course");
    }

    @Test
    void confirm_drops_the_frames_below() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        PointerLog log = new PointerLog(system);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        LocalInputRecord record = game.getLocalInputs();

        simulation.addTickListener(log);
        runTicks(simulation, system, CONFIRMED_TICKS, FIRST_POINTER);
        snapshot.capture(game);
        runTicks(simulation, system, TICK_COUNT - CONFIRMED_TICKS, FIRST_POINTER);

        int frameBytes = record.getFrameBytes();

        simulation.confirm(CONFIRMED_TICKS);

        Assertions.assertEquals(TICK_COUNT - CONFIRMED_TICKS, record.getFrameCount());
        Assertions.assertTrue(record.getFrameBytes() < frameBytes);

        simulation.restore(snapshot);
        log.runs.clear();
        runTicks(simulation, system, TICK_COUNT - CONFIRMED_TICKS, OTHER_POINTER);

        Assertions.assertEquals(List.of("rerun 4 104", "rerun 5 105"), log.runs, "the oldest kept frame decodes on its own");

        simulation.confirm(TICK_COUNT);

        Assertions.assertEquals(0, record.getFrameCount());
        Assertions.assertEquals(0, record.getFrameBytes());
    }

    @Test
    void confirm_should_keep_the_frame_bytes_bounded_when_it_keeps_only_the_last_frame() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        PointerLog log = new PointerLog(system);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        LocalInputRecord record = game.getLocalInputs();

        simulation.addTickListener(log);
        runTicks(simulation, system, 1, FIRST_POINTER);

        int keyFrameBytes = record.getFrameBytes();

        for (int round = 0; round < CONFIRM_ROUNDS; round++) {
            snapshot.capture(game);
            runTicks(simulation, system, 1, FIRST_POINTER);
            simulation.confirm(simulation.getTick() - 1);

            Assertions.assertEquals(1, record.getFrameCount(), "only the last frame stays");
            Assertions.assertEquals(keyFrameBytes, record.getFrameBytes(), "the kept frame is coded against no frame");
        }

        int lastTick = simulation.getTick() - 1;

        simulation.restore(snapshot);
        log.runs.clear();
        runTicks(simulation, system, 1, OTHER_POINTER);

        Assertions.assertEquals(List.of("rerun " + lastTick + " " + (FIRST_POINTER + lastTick)), log.runs, "the kept frame decodes");
    }
}

package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the per-tick machine inputs on the headless skirmish game: a first run records the values the client supplied, a run again after a restore
 * reads the values of the first run whatever the client supplies, the live values of the restore enter the next first run, a re-simulation
 * over several calls hands the live values to the client between the calls and keeps what it writes then, a course drop makes the dropped ticks
 * first runs again, and a confirm drops the frames below it while the later ones still decode.
 */
final class MachineInputRecordTest {
    private static final int TICK_COUNT = 6;
    private static final int FIRST_POINTER = 100;
    private static final int LIVE_POINTER = 900;
    private static final int OTHER_POINTER = 500;
    private static final int NEWER_POINTER = 950;
    private static final int DIRTY_TICK = 1;
    private static final int RESIMULATION_BUDGET = 2;
    private static final int KEY_STATE = 3;
    private static final int CONFIRMED_TICKS = 4;
    private static final int DROP_TICK = 2;
    private static final int CONFIRM_ROUNDS = 5;

    private static final @NotNull SystemKey<PointerSystem> KEY = SystemKey.of("pointer", PointerSystem.class);

    /**
     * Holds a pointer position and a key state that the client supplies before every tick, the simulation reads and may write.
     */
    private static final class PointerSystem implements GameSystem, MachineInputSource {
        int pointer;
        int keyState;

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void writeMachineInputs(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.pointer);
            writer.writeInt(this.keyState);
        }

        @Override
        public void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException {
            this.pointer  = reader.readInt();
            this.keyState = reader.readInt();
        }
    }

    /**
     * Notes the pointer each run of a tick read and whether the run was a run again, then writes the pointer as the simulation may.
     */
    private static final class PointerLog implements TickListener {
        private final @NotNull PointerSystem system;
        private final @NotNull Simulation simulation;

        private final @NotNull List<@NotNull String> runs;

        private PointerLog(@NotNull PointerSystem system, @NotNull Simulation simulation) {
            this.system     = system;
            this.simulation = simulation;

            this.runs = new ArrayList<>();
        }

        @Override
        public void onTick(@NotNull Game game, int tick) {
            String kind = this.simulation.isRerun() ? "rerun" : "first";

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
        PointerLog log = new PointerLog(system, simulation);
        MachineInputRecord record = game.getMachineInputs();

        simulation.addTickListener(log);
        system.keyState = KEY_STATE;
        runTicks(simulation, system, TICK_COUNT, FIRST_POINTER);

        Assertions.assertEquals(List.of(system), record.getSources());
        Assertions.assertEquals(TICK_COUNT, simulation.getFrontierTick());
        Assertions.assertEquals(TICK_COUNT, record.getFrameCount(), "no confirm dropped a frame");
        Assertions.assertTrue(record.getFrameBytes() > 0);
        Assertions.assertFalse(simulation.isRerun());
        Assertions.assertEquals("first 0 100", log.runs.getFirst());
        Assertions.assertEquals("first 5 105", log.runs.getLast());
        Assertions.assertThrows(IllegalStateException.class, () -> record.addSource(new PointerSystem()), "the sources are fixed once ticks ran");
    }

    @Test
    void rerun_applies_the_values_of_the_first_run() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        PointerLog log = new PointerLog(system, simulation);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        simulation.addTickListener(log);
        snapshot.capture(game, true);
        system.keyState = KEY_STATE;
        runTicks(simulation, system, TICK_COUNT, FIRST_POINTER);
        system.keyState = KEY_STATE + 1;
        simulation.restore(snapshot, false);
        log.runs.clear();
        runTicks(simulation, system, TICK_COUNT, OTHER_POINTER);

        Assertions.assertEquals(List.of("rerun 0 100", "rerun 1 101", "rerun 2 102", "rerun 3 103", "rerun 4 104", "rerun 5 105"), log.runs,
                                "a run again reads the values of the first run, not those the client supplies");
        Assertions.assertTrue(simulation.isRerun());
        Assertions.assertEquals(TICK_COUNT, game.getMachineInputs().getFrameCount());
    }

    @Test
    void restore_keeps_the_live_values_for_the_next_first_run() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        PointerLog log = new PointerLog(system, simulation);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        MachineInputRecord record = game.getMachineInputs();

        simulation.addTickListener(log);
        snapshot.capture(game, true);
        runTicks(simulation, system, TICK_COUNT, FIRST_POINTER);
        system.pointer  = LIVE_POINTER;
        system.keyState = KEY_STATE;
        simulation.restore(snapshot, false);

        Assertions.assertTrue(record.isLiveKept());

        simulation.tick();
        simulation.tick();
        simulation.restore(snapshot, false);
        log.runs.clear();

        for (int tick = 0; tick <= TICK_COUNT; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals("rerun 5 105", log.runs.get(TICK_COUNT - 1));
        Assertions.assertEquals("first 6 " + LIVE_POINTER, log.runs.getLast(), "a second restore keeps the values of the first one");
        Assertions.assertEquals(KEY_STATE, system.keyState);
        Assertions.assertFalse(record.isLiveKept(), "the first run took the kept values");
        Assertions.assertEquals(TICK_COUNT + 1, simulation.getFrontierTick());
    }

    @Test
    void resimulation_over_several_calls_keeps_the_values_the_client_writes_between_them() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Timeline timeline = new Timeline(game);
        PointerLog log = new PointerLog(system, timeline.getSimulation());

        timeline.getSimulation().addTickListener(log);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            system.pointer = FIRST_POINTER + tick;

            timeline.advance(TickInputs.NONE);
        }

        system.pointer = LIVE_POINTER;
        timeline.setInputs(DIRTY_TICK, TickInputs.NONE);
        log.runs.clear();

        Assertions.assertFalse(timeline.resimulate(RESIMULATION_BUDGET));
        Assertions.assertEquals(LIVE_POINTER, system.pointer, "between the calls the client holds the live values");

        system.pointer = NEWER_POINTER;
        timeline.setInputs(DIRTY_TICK + 1, TickInputs.NONE);

        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(NEWER_POINTER, system.pointer, "the present holds the values the client wrote last");

        timeline.advance(TickInputs.NONE);

        Assertions.assertEquals(List.of("rerun 1 101", "rerun 2 102", "rerun 2 102", "rerun 3 103", "rerun 4 104", "rerun 5 105",
                                        "first 6 " + NEWER_POINTER), log.runs,
                                "the runs again read the first runs, the next first run the values written between the calls");
    }

    @Test
    void course_drop_drops_the_frames_from_its_tick() throws IOException {
        Game game = createGame();
        PointerSystem system = game.getSystem(KEY);
        Timeline timeline = new Timeline(game);
        PointerLog log = new PointerLog(system, timeline.getSimulation());
        MachineInputRecord record = game.getMachineInputs();

        timeline.getSimulation().addTickListener(log);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            system.pointer = FIRST_POINTER + tick;

            timeline.advance(TickInputs.NONE);
        }

        system.pointer = LIVE_POINTER;
        timeline.rewind(DROP_TICK);
        timeline.truncate();

        Assertions.assertEquals(DROP_TICK, timeline.getSimulation().getFrontierTick());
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
        PointerLog log = new PointerLog(system, simulation);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        MachineInputRecord record = game.getMachineInputs();

        simulation.addTickListener(log);
        runTicks(simulation, system, CONFIRMED_TICKS, FIRST_POINTER);
        snapshot.capture(game, true);
        runTicks(simulation, system, TICK_COUNT - CONFIRMED_TICKS, FIRST_POINTER);

        int frameBytes = record.getFrameBytes();

        simulation.confirm(CONFIRMED_TICKS);

        Assertions.assertEquals(TICK_COUNT - CONFIRMED_TICKS, record.getFrameCount());
        Assertions.assertTrue(record.getFrameBytes() < frameBytes);

        simulation.restore(snapshot, false);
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
        PointerLog log = new PointerLog(system, simulation);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        MachineInputRecord record = game.getMachineInputs();

        simulation.addTickListener(log);
        runTicks(simulation, system, 1, FIRST_POINTER);

        int keyFrameBytes = record.getFrameBytes();

        for (int round = 0; round < CONFIRM_ROUNDS; round++) {
            snapshot.capture(game, true);
            runTicks(simulation, system, 1, FIRST_POINTER);
            simulation.confirm(simulation.getTick() - 1);

            Assertions.assertEquals(1, record.getFrameCount(), "only the last frame stays");
            Assertions.assertEquals(keyFrameBytes, record.getFrameBytes(), "the kept frame is coded against no frame");
        }

        int lastTick = simulation.getTick() - 1;

        simulation.restore(snapshot, false);
        log.runs.clear();
        runTicks(simulation, system, 1, OTHER_POINTER);

        Assertions.assertEquals(List.of("rerun " + lastTick + " " + (FIRST_POINTER + lastTick)), log.runs, "the kept frame decodes");
    }
}

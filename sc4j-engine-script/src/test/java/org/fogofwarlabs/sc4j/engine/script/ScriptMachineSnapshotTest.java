package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the snapshots of a script machine on the frame machines: a restored snapshot, in place or into the spare store after the memory grew,
 * runs every later frame as the captured machine did (outputs, state hashes and fuel per call), so does another machine that restores it, and
 * two machines from scratch agree on every frame. A trap and a deep recursion after a restore work as on a new machine. A snapshot leaves out
 * the stack of the Wasm code.
 */
@RequiresWasmtime
final class ScriptMachineSnapshotTest {
    private static final int CAPTURE_FRAME = 12;
    private static final int SHORT_RUN_FRAMES = 6;

    /**
     * The growth of the memory that the junk of {@link #GROWTH_SCRIPT} must exceed.
     */
    private static final long LARGE_GROWTH = 8L * 1024 * 1024;

    private static final @NotNull String GROWTH_SCRIPT = "var junk = []; for (var j = 0; j < 200000; j++) junk.push({ j: j, s: 'junk' + j });";

    private static void assertSameRun(@NotNull ScriptFrameScenario.FrameRun expected, @NotNull ScriptFrameScenario.FrameRun actual) {
        Assertions.assertEquals(expected.getOutputs(), actual.getOutputs(), "outputs");
        Assertions.assertEquals(expected.getStateHashes(), actual.getStateHashes(), "state hashes");
        Assertions.assertEquals(expected.getSteps(), actual.getSteps(), "steps per call");
        Assertions.assertEquals(expected.getFuels(), actual.getFuels(), "fuel per call");
    }

    private static void assertSameSnapshot(@NotNull ScriptSnapshot expected, @NotNull ScriptSnapshot actual) {
        int heapSize = expected.memorySize - expected.memoryStart;

        Assertions.assertEquals(expected.memoryStart, actual.memoryStart, "memory start");
        Assertions.assertEquals(expected.memorySize, actual.memorySize, "memory size");
        Assertions.assertTrue(Arrays.equals(expected.memory, 0, heapSize, actual.memory, 0, heapSize), "memory");
        Assertions.assertEquals(expected.stackPointer, actual.stackPointer, "stack pointer");
        Assertions.assertEquals(expected.randomState, actual.randomState, "random state");
        Assertions.assertEquals(expected.functionCount, actual.functionCount, "host functions");
    }

    @Test
    void restore_after_growth_runs_the_frames_again() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = ScriptFrameScenario.createMachine(runtime)) {
            ScriptFrameScenario.runFrames(machine, 1, CAPTURE_FRAME);

            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);

            ScriptFrameScenario.FrameRun first = ScriptFrameScenario.runFrames(machine, CAPTURE_FRAME + 1, ScriptFrameScenario.FRAME_COUNT);

            Assertions.assertTrue(machine.getMemorySize() > snapshot.getMemorySize(), "the frames grow the memory");

            snapshot.restore(machine);

            assertSameSnapshot(snapshot, ScriptFrameScenario.captureSnapshot(machine));

            ScriptFrameScenario.FrameRun second = ScriptFrameScenario.runFrames(machine, CAPTURE_FRAME + 1, ScriptFrameScenario.FRAME_COUNT);

            assertSameRun(first, second);
        }
    }

    @Test
    void restore_in_place_runs_the_frames_again() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = ScriptFrameScenario.createMachine(runtime)) {
            ScriptFrameScenario.runFrames(machine, 1, ScriptFrameScenario.FRAME_COUNT);

            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);
            int lastFrame = ScriptFrameScenario.FRAME_COUNT + SHORT_RUN_FRAMES;

            ScriptFrameScenario.FrameRun first = ScriptFrameScenario.runFrames(machine, ScriptFrameScenario.FRAME_COUNT + 1, lastFrame);

            Assertions.assertEquals(snapshot.getMemorySize(), machine.getMemorySize(), "the short run keeps the memory size");

            snapshot.restore(machine);

            assertSameSnapshot(snapshot, ScriptFrameScenario.captureSnapshot(machine));

            ScriptFrameScenario.FrameRun second = ScriptFrameScenario.runFrames(machine, ScriptFrameScenario.FRAME_COUNT + 1, lastFrame);

            assertSameRun(first, second);
        }
    }

    @Test
    void restore_after_a_large_growth_runs_the_frames_again() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = ScriptFrameScenario.createMachine(runtime)) {
            ScriptFrameScenario.runFrames(machine, 1, CAPTURE_FRAME);

            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);

            ScriptFrameScenario.FrameRun first = ScriptFrameScenario.runFrames(machine, CAPTURE_FRAME + 1, ScriptFrameScenario.FRAME_COUNT);

            machine.evaluate("<growth>", GROWTH_SCRIPT);

            Assertions.assertTrue(machine.getMemorySize() > snapshot.getMemorySize() + LARGE_GROWTH, "the junk grows the memory a lot");

            snapshot.restore(machine);

            ScriptFrameScenario.FrameRun second = ScriptFrameScenario.runFrames(machine, CAPTURE_FRAME + 1, ScriptFrameScenario.FRAME_COUNT);

            assertSameRun(first, second);
        }
    }

    @Test
    void another_machine_runs_the_frames_of_a_restored_snapshot() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = ScriptFrameScenario.createMachine(runtime);
             ScriptMachine target = ScriptFrameScenario.createBareMachine(runtime)) {
            ScriptFrameScenario.runFrames(machine, 1, CAPTURE_FRAME);

            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);

            ScriptFrameScenario.FrameRun first = ScriptFrameScenario.runFrames(machine, CAPTURE_FRAME + 1, ScriptFrameScenario.FRAME_COUNT);

            snapshot.restore(target);

            assertSameSnapshot(snapshot, ScriptFrameScenario.captureSnapshot(target));

            ScriptFrameScenario.FrameRun second = ScriptFrameScenario.runFrames(target, CAPTURE_FRAME + 1, ScriptFrameScenario.FRAME_COUNT);

            assertSameRun(first, second);
        }
    }

    @Test
    void independent_machines_agree_on_every_frame() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine first = ScriptFrameScenario.createMachine(runtime);
             ScriptMachine second = ScriptFrameScenario.createMachine(runtime)) {
            ScriptFrameScenario.FrameRun firstRun = ScriptFrameScenario.runFrames(first, 1, ScriptFrameScenario.FRAME_COUNT);
            ScriptFrameScenario.FrameRun secondRun = ScriptFrameScenario.runFrames(second, 1, ScriptFrameScenario.FRAME_COUNT);

            assertSameRun(firstRun, secondRun);
            Assertions.assertEquals(ScriptFrameScenario.FRAMES_DIGEST, ScriptFrameScenario.computeDigest(firstRun));
        }
    }

    @Test
    void restore_trap_and_recursion_work_in_one_machine() throws IOException, ScriptException {
        try (ScriptMachine machine = ScriptFrameScenario.createMachine(ScriptTestResources.requireScriptRuntime())) {
            ScriptFrameScenario.checkRestoreTrapAndRecursion(machine);
        }
    }

    @Test
    void snapshot_leaves_out_the_stack_of_the_wasm_code() throws IOException, ScriptException {
        try (ScriptMachine machine = ScriptFrameScenario.createMachine(ScriptTestResources.requireScriptRuntime())) {
            ScriptFrameScenario.runFrames(machine, 1, CAPTURE_FRAME);

            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);

            Assertions.assertTrue(snapshot.memoryStart > 0, "the stack lies at the start of the memory");
            Assertions.assertEquals(snapshot.memorySize - snapshot.memoryStart, snapshot.memory.length, "the snapshot holds the memory above it");
        }
    }

    @Test
    void outputs_follow_the_frame_script() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = ScriptFrameScenario.createMachine(runtime)) {
            List<String> outputs = ScriptFrameScenario.runFrames(machine, 1, 2).getOutputs();

            Assertions.assertTrue(outputs.get(0).startsWith("f1 r="), outputs.get(0));
            Assertions.assertTrue(outputs.get(1).contains("host=2.5/62"), outputs.get(1));
            Assertions.assertTrue(outputs.get(1).contains("now=" + ScriptFrameScenario.DATE_NOW), outputs.get(1));
        }
    }

    @Test
    void snapshot_of_another_machine_shape_is_refused() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = ScriptFrameScenario.createBareMachine(runtime);
             ScriptMachine other = runtime.createMachine(new ScriptMachineSettings.Builder(ScriptFrameScenario.SEED).build())) {
            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);

            Assertions.assertThrows(IllegalArgumentException.class, () -> snapshot.restore(other));
            Assertions.assertThrows(IllegalArgumentException.class, () -> other.restoreSnapshot(new ScriptSnapshot()));
        }
    }
}

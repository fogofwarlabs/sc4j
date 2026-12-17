package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Builds the frame machines of the script machine tests: machines with the host functions {@code hostAdd}, {@code hostGameValue} and
 * {@code hostLog}, the frame scripts {@code frame-features.js} and {@code frame-modern.js} and the heap of {@code buildBig()}, whose
 * {@code frame(n)} calls return one output line each.
 */
final class ScriptFrameScenario {
    /**
     * The seed of every frame machine.
     */
    static final long SEED = 0x5C4A_2026_1206_00B5L;
    /**
     * The time of the clock of every frame machine in milliseconds since 1970 (2026-01-01T00:00:00Z).
     */
    static final long DATE_NOW = 1_767_225_600_000L;

    /**
     * The number of frames of a full run.
     */
    static final int FRAME_COUNT = 36;
    /**
     * The SHA-256 digest of a full run from a new frame machine: the output, the state hash, the steps and the fuel of every frame
     * ({@link #computeDigest}). It is the same on every platform, compiled or precompiled.
     */
    static final @NotNull String FRAMES_DIGEST = "0568bbbc580d527ab4489ea79e2998f33c8db46eb3c745af9a1c85cf04422127";

    private static final @NotNull String FRAME_FUNCTION = "frame";
    private static final @NotNull String SETUP_FILE_NAME = "<setup>";
    private static final @NotNull String BIG_HEAP_SCRIPT = "buildBig();";

    private static final int GAME_VALUE_FACTOR = 31;
    private static final int GAME_VALUE_MODULUS = 1009;

    private static final int CAPTURE_FRAME = 12;

    private static final long SOFT_FUEL_LIMIT = 100_000_000L;
    private static final long HARD_FUEL_LIMIT = 1_000_000_000L;
    private static final @NotNull String FLOOD_FUNCTION = "flood";
    private static final @NotNull String FLOOD_SCRIPT = "function flood() { var a = new Float64Array(1000000); var n = 0; while (true) a.fill(n++); }";

    private static final @NotNull String DEEP_RECURSION_SCRIPT = "function deep(n) { return n === 0 ? 0 : 1 + deep(n - 1); } " +
                                                                 "try { deep(10000000); } catch (e) { e.name }";

    /**
     * Holds a run of frames: the output of every frame, the state hash of the machine after it and the steps and the fuel of its call.
     */
    static final class FrameRun {
        private final @NotNull List<@NotNull String> outputs;
        private final @NotNull List<@NotNull Long> stateHashes;
        private final @NotNull List<@NotNull Long> steps;
        private final @NotNull List<@NotNull Long> fuels;

        FrameRun() {
            this.outputs     = new ArrayList<>();
            this.stateHashes = new ArrayList<>();
            this.steps       = new ArrayList<>();
            this.fuels       = new ArrayList<>();
        }

        /**
         * @return the output of every frame
         */
        @NotNull List<@NotNull String> getOutputs() {
            return this.outputs;
        }

        /**
         * @return the state hash of the machine after every frame
         */
        @NotNull List<@NotNull Long> getStateHashes() {
            return this.stateHashes;
        }

        /**
         * @return the steps of every frame's call
         */
        @NotNull List<@NotNull Long> getSteps() {
            return this.steps;
        }

        /**
         * @return the fuel of every frame's call
         */
        @NotNull List<@NotNull Long> getFuels() {
            return this.fuels;
        }
    }

    /**
     * Creates a frame machine with its scripts and its heap.
     *
     * @param runtime the script runtime
     * @return the created {@link ScriptMachine} instance
     * @throws IOException     if a script is missing
     * @throws ScriptException if a script fails
     */
    static @NotNull ScriptMachine createMachine(@NotNull ScriptRuntime runtime) throws IOException, ScriptException {
        ScriptMachine machine = createBareMachine(runtime);

        try {
            machine.evaluate("frame-features.js", ScriptTestResources.readScript("frame-features.js"));
            machine.evaluate("frame-modern.js", ScriptTestResources.readScript("frame-modern.js"));
            machine.evaluate(SETUP_FILE_NAME, BIG_HEAP_SCRIPT);
        } catch (IOException | ScriptException | RuntimeException exception) {
            machine.close();

            throw exception;
        }

        return machine;
    }

    /**
     * Creates a machine with the settings and the host functions of a frame machine but without its scripts, a target for the snapshots of
     * frame machines.
     *
     * @param runtime the script runtime
     * @return the created {@link ScriptMachine} instance
     * @throws ScriptException if a host function cannot be defined
     */
    static @NotNull ScriptMachine createBareMachine(@NotNull ScriptRuntime runtime) throws ScriptException {
        ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setClock(() -> DATE_NOW).build());

        try {
            machine.defineFunction("hostAdd", 2, call -> call.getDouble(0) + call.getDouble(1));
            machine.defineFunction("hostGameValue", 1, call -> call.getInt(0) * GAME_VALUE_FACTOR % GAME_VALUE_MODULUS);
            machine.defineFunction("hostLog", 1, call -> {
                call.getString(0);

                return null;
            });
        } catch (ScriptException | RuntimeException exception) {
            machine.close();

            throw exception;
        }

        return machine;
    }

    /**
     * Runs frames on a frame machine.
     *
     * @param machine    the machine
     * @param firstFrame the first frame
     * @param lastFrame  the last frame
     * @return the run
     * @throws ScriptException if a frame fails
     */
    static @NotNull FrameRun runFrames(@NotNull ScriptMachine machine, int firstFrame, int lastFrame) throws ScriptException {
        FrameRun run = new FrameRun();

        for (int frame = firstFrame; frame <= lastFrame; frame++) {
            run.outputs.add(String.valueOf(machine.call(FRAME_FUNCTION, frame)));
            run.steps.add(machine.getLastCallUsage().getSteps());
            run.fuels.add(machine.getLastCallUsage().getFuel());
            run.stateHashes.add(computeStateHash(machine));
        }

        return run;
    }

    /**
     * Restores a snapshot of a frame machine, runs the frames after it again, traps a call on its hard fuel limit and recurses deep: the runs
     * agree, the trap returns the machine to its state before the call and the recursion ends with a {@code RangeError}.
     *
     * @param machine a new frame machine
     * @throws ScriptException if a frame fails
     */
    static void checkRestoreTrapAndRecursion(@NotNull ScriptMachine machine) throws ScriptException {
        runFrames(machine, 1, CAPTURE_FRAME);

        ScriptSnapshot snapshot = captureSnapshot(machine);
        FrameRun first = runFrames(machine, CAPTURE_FRAME + 1, FRAME_COUNT);

        snapshot.restore(machine);

        FrameRun second = runFrames(machine, CAPTURE_FRAME + 1, FRAME_COUNT);

        Assertions.assertEquals(first.getOutputs(), second.getOutputs());
        Assertions.assertEquals(first.getStateHashes(), second.getStateHashes());

        machine.evaluate("flood.js", FLOOD_SCRIPT);
        machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

        long stateHash = computeStateHash(machine);

        ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call(FLOOD_FUNCTION));

        Assertions.assertTrue(trap.isOutOfFuel());
        Assertions.assertTrue(trap.isRecovered());
        Assertions.assertEquals(stateHash, computeStateHash(machine));
        Assertions.assertEquals("RangeError", machine.evaluate("deep.js", DEEP_RECURSION_SCRIPT));
    }

    /**
     * Captures a new snapshot of a machine.
     *
     * @param machine the machine
     * @return the snapshot
     */
    static @NotNull ScriptSnapshot captureSnapshot(@NotNull ScriptMachine machine) {
        ScriptSnapshot snapshot = new ScriptSnapshot();

        snapshot.capture(machine);

        return snapshot;
    }

    /**
     * Computes the state hash of a machine alone.
     *
     * @param machine the machine
     * @return the state hash
     */
    static long computeStateHash(@NotNull ScriptMachine machine) {
        StateHash hash = new StateHash();

        machine.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }

    /**
     * Computes the SHA-256 digest of a run: one line per frame with its output, state hash, steps and fuel.
     *
     * @param run the run
     * @return the digest in hex digits
     */
    static @NotNull String computeDigest(@NotNull FrameRun run) {
        MessageDigest digest;

        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw Exceptions.newIllegalStateException(exception, "The JDK has no SHA-256");
        }

        for (int index = 0; index < run.outputs.size(); index++) {
            String line = run.outputs.get(index) + " hash=" + Long.toHexString(run.stateHashes.get(index)) + " steps=" + run.steps.get(index) +
                          " fuel=" + run.fuels.get(index) + '\n';

            digest.update(line.getBytes(StandardCharsets.UTF_8));
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    private ScriptFrameScenario() {
    }
}

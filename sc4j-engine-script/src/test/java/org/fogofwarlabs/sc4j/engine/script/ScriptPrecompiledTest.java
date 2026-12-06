package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Objects;

/**
 * Tests the script runtime as a distribution loads it: the wasmtime library with the precompiled QuickJS build, from the folder that the
 * system property {@value ScriptRuntime#LIBRARY_PATH_PROPERTY} names. The frames give the digest of the compiled module, and a restore, a trap
 * and a deep recursion work as there. The build task {@code precompiledTest} runs it in a JVM of its own; without the property it is skipped.
 */
final class ScriptPrecompiledTest {
    private static @Nullable ScriptRuntime runtime;

    @BeforeAll
    static void openRuntime() throws IOException {
        String folder = System.getProperty(ScriptRuntime.LIBRARY_PATH_PROPERTY, "");

        Assumptions.assumeFalse(folder.isBlank(), "The system property " + ScriptRuntime.LIBRARY_PATH_PROPERTY + " names no folder");

        runtime = ScriptRuntime.open();
    }

    @AfterAll
    static void closeRuntime() {
        if (runtime != null) {
            runtime.close();
        }
    }

    @Test
    void runtime_loads_the_precompiled_build() {
        Assertions.assertTrue(Objects.requireNonNull(runtime).isPrecompiled());
    }

    @Test
    void frames_give_the_digest_of_the_compiled_module() throws IOException, ScriptException {
        try (ScriptMachine machine = ScriptFrameScenario.createMachine(Objects.requireNonNull(runtime))) {
            ScriptFrameScenario.FrameRun run = ScriptFrameScenario.runFrames(machine, 1, ScriptFrameScenario.FRAME_COUNT);

            Assertions.assertEquals(ScriptFrameScenario.FRAMES_DIGEST, ScriptFrameScenario.computeDigest(run));
        }
    }

    @Test
    void restore_trap_and_recursion_work_on_the_precompiled_build() throws IOException, ScriptException {
        try (ScriptMachine machine = ScriptFrameScenario.createMachine(Objects.requireNonNull(runtime))) {
            ScriptFrameScenario.checkRestoreTrapAndRecursion(machine);
        }
    }
}

package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Objects;

/**
 * Tests the script runtime as the user package loads it: the wasmtime library with the precompiled QuickJS build, from the folder that the
 * system property {@code org.fogofwarlabs.sc4j.wasmtime.librarypath} names. The frames give the digest of the compiled module, and a
 * restore, a trap and a deep recursion work as with the compiled module. The build task {@code precompiledTest} runs it in a JVM of its own;
 * without the property it fails.
 */
final class ScriptPrecompiledTest {
    private static final @NotNull String LIBRARY_PATH_PROPERTY = "org.fogofwarlabs.sc4j.wasmtime.librarypath";

    private static @Nullable WorkService work;
    private static @Nullable ScriptRuntime runtime;

    @BeforeAll
    static void openRuntime() throws IOException {
        String folder = System.getProperty(LIBRARY_PATH_PROPERTY, "");

        Assertions.assertFalse(folder.isBlank(), "The system property " + LIBRARY_PATH_PROPERTY + " names no folder");

        WorkService opened = WorkService.create(WorkSettings.createDefault());

        work    = opened;
        runtime = ScriptRuntime.open(opened.getRoot());
    }

    @AfterAll
    static void closeRuntime() {
        if (runtime != null) {
            runtime.close();
        }

        if (work != null) {
            work.close();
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

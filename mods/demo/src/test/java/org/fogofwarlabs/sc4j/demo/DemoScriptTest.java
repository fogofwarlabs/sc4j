package org.fogofwarlabs.sc4j.demo;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachineSettings;
import org.fogofwarlabs.sc4j.engine.script.ScriptRuntime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests that the demo reaches the engine's script host: the runtime of the folder that the system property
 * {@code org.fogofwarlabs.sc4j.wasmtime.librarypath} names loads the precompiled QuickJS build, and its machine runs a script with a host
 * function of the demo.
 */
final class DemoScriptTest {
    private static final String LIBRARY_PATH_PROPERTY = "org.fogofwarlabs.sc4j.wasmtime.librarypath";

    private static final long SEED = 20261206L;
    private static final int UNIT_COST = 50;

    @Test
    void script_host_runs_a_script_with_a_demo_function() throws IOException, ScriptException {
        String folder = System.getProperty(LIBRARY_PATH_PROPERTY, "");

        Assumptions.assumeFalse(folder.isBlank(), "The system property " + LIBRARY_PATH_PROPERTY + " names no folder");

        Path libraryFile = Path.of(folder).resolve(System.mapLibraryName("wasmtime"));

        Assumptions.assumeTrue(Files.isRegularFile(libraryFile), "The build staged no wasmtime library");

        try (ScriptRuntime runtime = ScriptRuntime.open();
             ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build())) {
            machine.defineFunction("unitCost", 1, call -> call.getInt(0) * UNIT_COST);

            Assertions.assertTrue(runtime.isPrecompiled());
            Assertions.assertEquals(3 * UNIT_COST, machine.evaluate("demo.js", "unitCost(3)"));
        }
    }
}

package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the closing of a script runtime: a closed runtime creates no machine, and its open machines run until each closes.
 */
@RequiresWasmtime
final class ScriptRuntimeTest {
    private static final long SEED = 0x5C4A_2026_1206_00B9L;
    private static final @NotNull String FILE_NAME = "<test>";

    private static @NotNull ScriptMachineSettings createSettings() {
        return new ScriptMachineSettings.Builder(SEED).build();
    }


    @Test
    void create_machine_should_fail_when_the_runtime_is_closed() throws IOException {
        ScriptRuntime runtime = WasmtimeTestResources.openScriptRuntime();

        runtime.close();
        runtime.close();

        Assertions.assertThrows(IllegalStateException.class, () -> runtime.createMachine(createSettings()));
    }

    @Test
    void close_should_keep_the_open_machines_running_until_each_closes() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.openScriptRuntime();
        ScriptMachine first = runtime.createMachine(createSettings());
        ScriptMachine second = runtime.createMachine(createSettings());

        runtime.close();

        Assertions.assertThrows(IllegalStateException.class, () -> runtime.createMachine(createSettings()));
        Assertions.assertEquals(2, first.evaluate(FILE_NAME, "1 + 1"));

        first.close();

        Assertions.assertEquals("open", second.evaluate(FILE_NAME, "'open'"));

        // The restore of a smaller memory creates a new store from the compiled code.
        ScriptSnapshot snapshot = new ScriptSnapshot();

        snapshot.capture(second);
        second.run(FILE_NAME, "var large = new Uint8Array(33554432);");
        snapshot.restore(second);

        Assertions.assertEquals("undefined", second.evaluate(FILE_NAME, "typeof large"));

        second.close();
        second.close();
        runtime.close();
    }
}

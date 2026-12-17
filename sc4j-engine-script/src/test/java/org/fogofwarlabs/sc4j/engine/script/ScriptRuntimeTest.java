package org.fogofwarlabs.sc4j.engine.script;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the life of a script runtime: it refuses to close while one of its machines is open, and a closed runtime creates no machine.
 */
@RequiresWasmtime
final class ScriptRuntimeTest {
    private static final long SEED = 0x5C4A_2026_1206_00B9L;

    @Test
    void runtime_refuses_to_close_while_a_machine_is_open() throws IOException {
        ScriptRuntime runtime = ScriptTestResources.openScriptRuntime();
        ScriptMachineSettings settings = new ScriptMachineSettings.Builder(SEED).build();
        ScriptMachine machine = runtime.createMachine(settings);

        Assertions.assertThrows(IllegalStateException.class, runtime::close);

        machine.close();
        runtime.close();
        runtime.close();

        Assertions.assertThrows(IllegalStateException.class, () -> runtime.createMachine(settings));
    }
}

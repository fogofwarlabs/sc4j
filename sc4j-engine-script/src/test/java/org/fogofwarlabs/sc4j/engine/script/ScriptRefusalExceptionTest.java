package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the errors that a script receives for the refusals of host functions: their type, message and properties.
 */
@RequiresWasmtime
final class ScriptRefusalExceptionTest {
    private static final long SEED = 0x5C4A_2026_1231_0002L;
    private static final long ADDRESS = 0xFFFF_FFF0L;

    private static @NotNull ScriptMachine createMachine() throws IOException {
        return WasmtimeTestResources.requireScriptRuntime().createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }

    private static @NotNull ScriptRefusalException createRefusal() {
        Map<String, Object> range = new LinkedHashMap<>();

        range.put("from", 1);
        range.put("to", ScriptNull.INSTANCE);

        return ScriptRefusalException.newRangeError("no memory at {0}", ADDRESS)
                                     .setProperty("code", "missing")
                                     .setProperty("address", ADDRESS)
                                     .setProperty("range", range);
    }


    @Test
    void refusal_is_an_error_of_its_type_with_its_properties() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("read", 0, call -> {
                throw createRefusal();
            });
            machine.defineFunction("write", 0, call -> {
                throw ScriptRefusalException.newTypeError("no");
            });

            Assertions.assertEquals(List.of("RangeError", createRefusal().getMessage(), true, "missing", (double) ADDRESS, List.of("from", "to"),
                                            List.of("code", "address", "range")),
                                    machine.evaluate("<test>", """
                                                               try { read(); } catch (error) {
                                                                   [error.name, error.message, error instanceof RangeError, error.code, error.address,
                                                                    Object.keys(error.range), Object.keys(error)]
                                                               }
                                                               """));
            Assertions.assertEquals(true, machine.evaluate("read.js", "function run() { read(); }\ntry { run(); } catch (error) { " +
                                                                      "error.stack.includes('run (read.js:1') }"));
            Assertions.assertEquals("TypeError: no", machine.evaluate("<test>", "try { write(); } catch (error) { String(error) }"));

            ScriptException exception = Assertions.assertThrows(ScriptException.class, () -> machine.evaluate("<test>", "read()"));

            Assertions.assertEquals("RangeError", exception.findErrorName());
        }
    }

    @Test
    void set_property_should_reject_a_value_that_is_not_plain() {
        ScriptRefusalException refusal = ScriptRefusalException.newError("no");

        Assertions.assertThrows(IllegalArgumentException.class, () -> refusal.setProperty("code", new Object()));
        Assertions.assertTrue(refusal.getProperties().isEmpty());
    }

    @Test
    void an_assignment_that_throws_replaces_the_refusal() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("read", 0, call -> {
                throw createRefusal();
            });

            Assertions.assertEquals("missing,RangeError", machine.evaluate("<test>", """
                                                                                     var seen = null;
                                                                                     Object.defineProperty(Error.prototype, 'code', {
                                                                                         set(value) { seen = value; }, configurable: true
                                                                                     });
                                                                                     try { read(); } catch (error) { `${seen},${error.name}` }
                                                                                     """));
            Assertions.assertEquals("Error: refused", machine.evaluate("<test>", """
                                                                                 Object.defineProperty(Error.prototype, 'code', {
                                                                                     set() { throw new Error('refused'); }, configurable: true
                                                                                 });
                                                                                 try { read(); } catch (error) { String(error) }
                                                                                 """));
        }
    }

    @Test
    void an_error_that_no_catch_stops_ends_the_call_unchanged() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.setBudget(ScriptBudget.ofSteps(100_000));
            machine.defineFunction("read", 0, call -> {
                throw createRefusal();
            });
            machine.defineFunction("spin", 0, call -> {
                try {
                    return call.getMachine().evaluate("<spin>", "for (;;) {}");
                } catch (ScriptBudgetException exception) {
                    throw createRefusal();
                }
            });
            machine.evaluate("<test>", "Object.defineProperty(Error.prototype, 'code', {set() { for (;;) {} }, configurable: true}); 0");

            Assertions.assertThrows(ScriptBudgetException.class, () -> machine.evaluate("<test>", "try { spin(); } catch (error) { 1 }"));
            Assertions.assertThrows(ScriptBudgetException.class, () -> machine.evaluate("<test>", "try { read(); } catch (error) { 1 }"));
            Assertions.assertEquals(2, machine.evaluate("<test>", "1 + 1"));
        }
    }

    @Test
    void a_refusal_without_free_memory_ends_the_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            String large = "x".repeat((int) ScriptMachineSettings.DEFAULT_MEMORY_LIMIT);

            machine.defineFunction("read", 0, call -> {
                throw ScriptRefusalException.newError("no").setProperty("text", large);
            });

            Assertions.assertThrows(ScriptMemoryException.class, () -> machine.evaluate("<test>", "try { read(); } catch (error) { 1 }"));
            Assertions.assertEquals(2, machine.evaluate("<test>", "1 + 1"));
        }
    }
}

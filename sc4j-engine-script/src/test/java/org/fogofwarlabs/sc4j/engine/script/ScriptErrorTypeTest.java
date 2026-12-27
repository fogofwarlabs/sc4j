package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the error types between host and script: the errors that host functions throw, argument errors and the error name of a script
 * exception.
 */
@RequiresWasmtime
final class ScriptErrorTypeTest {
    private static final long SEED = 0x5C4A_2026_1206_00B9L;

    private static final @NotNull String MESSAGE = "refused";

    private static @NotNull ScriptMachine createMachine() throws IOException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        return runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }


    @Test
    void host_function_throws_an_error_of_each_type() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            for (ScriptErrorType type : ScriptErrorType.values()) {
                String functionName = "hostThrow" + type.getName();
                String constructorName = type.getName();

                machine.defineFunction(functionName, 0, call -> {
                    throw new ScriptException(type, MESSAGE);
                });

                String script = "try { " + functionName + "(); } catch (e) { [e instanceof " + constructorName + ", Object.getPrototypeOf(e) === " +
                                constructorName + ".prototype, e.name, e.message].join() }";

                Assertions.assertEquals("true,true," + constructorName + ',' + MESSAGE, machine.evaluate("<test>", script), constructorName);
            }
        }
    }

    @Test
    void host_function_error_of_another_name_or_none_is_an_error() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostThrowPlain", 0, call -> {
                throw new ScriptException(MESSAGE);
            });
            machine.defineFunction("hostThrowOther", 0, call -> {
                throw new ScriptException("EvalError", MESSAGE, MESSAGE, null, null);
            });

            Assertions.assertEquals("Error,refused", machine.evaluate("<test>", "try { hostThrowPlain(); } catch (e) { [e.name, e.message].join() }"));
            Assertions.assertEquals("Error,refused", machine.evaluate("<test>", "try { hostThrowOther(); } catch (e) { [e.name, e.message].join() }"));
        }
    }

    @Test
    void argument_errors_are_type_errors() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostSum", 2, call -> call.getInt(0) + call.getInt(1));

            Assertions.assertEquals("true,hostSum: argument 0 is not an integer",
                                    machine.evaluate("<test>", "try { hostSum(1.5, 2); } catch (e) { [e instanceof TypeError, e.message].join() }"));

            ScriptException exception = Assertions.assertThrows(ScriptException.class, () -> machine.evaluate("<test>", "hostSum('1', 2)"));

            Assertions.assertEquals("TypeError", exception.getErrorName());
        }
    }

    @Test
    void script_exception_names_the_thrown_error() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("errors.js", """
                                          class GameError extends Error {
                                              constructor(message) { super(message); this.name = 'GameError'; }
                                          }
                                          function failRange() { throw new RangeError('range'); }
                                          function failOwn() { throw new GameError('own'); }
                                          function failText() { throw 'text'; }
                                          """);

            ScriptException range = Assertions.assertThrows(ScriptException.class, () -> machine.call("failRange"));
            ScriptException own = Assertions.assertThrows(ScriptException.class, () -> machine.call("failOwn"));
            ScriptException text = Assertions.assertThrows(ScriptException.class, () -> machine.call("failText"));

            Assertions.assertEquals("RangeError", range.getErrorName());
            Assertions.assertEquals("range", range.getErrorMessage());
            Assertions.assertEquals("RangeError: range", range.getMessage());
            Assertions.assertEquals("GameError", own.getErrorName());
            Assertions.assertEquals("own", own.getErrorMessage());
            Assertions.assertNull(text.getErrorName());
            Assertions.assertNull(text.getErrorMessage());
            Assertions.assertEquals("text", text.getMessage());
            Assertions.assertEquals("ReferenceError",
                                    Assertions.assertThrows(ScriptException.class, () -> machine.evaluate("<test>", "missingName")).getErrorName());
        }
    }

    @Test
    void error_of_a_nested_call_keeps_its_type_through_a_host_function() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("fail.js", "function fail() { null.x; }");
            machine.defineFunction("hostFail", 0, call -> call.getMachine().call("fail"));

            Assertions.assertEquals(Boolean.TRUE, machine.evaluate("<test>", "try { hostFail(); } catch (e) { e instanceof TypeError }"));
        }
    }

    @Test
    void error_of_a_nested_call_keeps_its_message_through_a_host_function() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("fail.js", """
                                        class GameError extends Error {
                                            constructor(message) { super(message); this.name = 'GameError'; }
                                        }
                                        function failType() { throw new TypeError('x'); }
                                        function failOwn() { throw new GameError('own'); }
                                        """);
            machine.defineFunction("hostFailType", 0, call -> call.getMachine().call("failType"));
            machine.defineFunction("hostFailOwn", 0, call -> call.getMachine().call("failOwn"));

            Assertions.assertEquals("TypeError: x", machine.evaluate("<test>", "try { hostFailType(); } catch (e) { String(e) }"));
            Assertions.assertEquals("Error: GameError: own", machine.evaluate("<test>", "try { hostFailOwn(); } catch (e) { String(e) }"));
        }
    }
}

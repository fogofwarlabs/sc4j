package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the syntax check of a script machine: code that compiles has no error and does not run, a syntax error has its line and its column
 * in characters, and code nested too deep for the compiler has an error without a position.
 */
final class ScriptSyntaxErrorTest {
    private static final long SEED = 0x5C4A_2026_1206_00B8L;

    private static final int NESTING = 1_000_000;

    private static @NotNull ScriptMachine createMachine() throws IOException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        return runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }

    @Test
    void code_that_compiles_has_no_error_and_does_not_run() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            Assertions.assertNull(machine.checkSyntax("ok.js", "var ran = true; function declared() {}"));
            Assertions.assertEquals("undefined,undefined", machine.evaluate("<test>", "[typeof ran, typeof declared].join()"));
        }
    }

    @Test
    void syntax_error_has_its_line_and_column() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptSyntaxError error = machine.checkSyntax("broken.js", "let a = 1;\nlet b = ;");

            Assertions.assertNotNull(error);
            Assertions.assertEquals("SyntaxError", error.getErrorName());
            Assertions.assertFalse(error.getMessage().isEmpty());
            Assertions.assertEquals(2, error.getLine());
            Assertions.assertEquals(9, error.getColumn());
        }
    }

    @Test
    void column_counts_characters_not_bytes() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptSyntaxError error = machine.checkSyntax("text.js", "var s = '\u00fc\u00fc'; )");

            Assertions.assertNotNull(error);
            Assertions.assertEquals(1, error.getLine());
            Assertions.assertEquals(15, error.getColumn());
        }
    }

    @Test
    void code_nested_too_deep_has_an_error_without_a_position() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptSyntaxError error = machine.checkSyntax("deep.js", "(".repeat(NESTING));

            Assertions.assertNotNull(error);
            Assertions.assertEquals("RangeError", error.getErrorName());
            Assertions.assertEquals(ScriptSyntaxError.NO_POSITION, error.getLine());
            Assertions.assertEquals(ScriptSyntaxError.NO_POSITION, error.getColumn());
            Assertions.assertEquals(2, machine.evaluate("<test>", "1 + 1"));
        }
    }

    @Test
    void host_function_checks_the_syntax_within_a_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostCheck", 1, call -> {
                ScriptSyntaxError error = call.getMachine().checkSyntax("checked.js", call.getString(0));

                return error == null ? "ok" : error.getErrorName() + ' ' + error.getLine() + ':' + error.getColumn();
            });

            Assertions.assertEquals("ok SyntaxError 1:5", machine.evaluate("<test>", "hostCheck('1 + 1') + ' ' + hostCheck('1 + ')"));
        }
    }
}

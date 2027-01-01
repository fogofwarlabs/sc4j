package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests the global objects of an installed script API definition in scripts and in preludes, and the exceptions of its functions.
 */
@RequiresWasmtime
final class ScriptApiInstallationTest {
    private static final long SEED = 0x5C4A_2026_1231_0001L;

    private static @NotNull ScriptMachine createMachine() throws IOException {
        return WasmtimeTestResources.requireScriptRuntime().createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }

    /**
     * Creates a definition with the script namespaces {@code game} and {@code game.unit}, a host namespace and a prelude that replaces a member.
     */
    private static @NotNull ScriptApiDefinition createDefinition() {
        ScriptApiDefinition definition = new ScriptApiDefinition();
        ScriptNamespace game = definition.createNamespace("game");

        game.defineFunction("getName", 0, call -> call.getFunctionName());
        game.createNamespace("unit").defineFunction("getIds", 1, call -> List.of(call.getInt(0), 2));
        definition.createHostNamespace("runtime").defineFunction("double", 1, call -> call.getInt(0) * 2);
        definition.addPrelude("game.js", """
                                         (function () {
                                             const {getIds} = game.unit;
                                             const {double} = host.runtime;
                                             game.unit.getIds = first => Object.freeze(getIds(double(first)));
                                             game.isSame = host.game === game;
                                         })();
                                         """);

        return definition;
    }

    private static @NotNull String readMessage(@NotNull ScriptMachine machine, @NotNull String expression) throws ScriptException {
        return (String) machine.evaluate("<test>", "try { " + expression + "; } catch (error) { `${error.name}: ${error.message}` }");
    }


    @Test
    void script_namespaces_are_frozen_after_the_preludes() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            createDefinition().install(machine);

            Assertions.assertEquals("game.getName", machine.evaluate("<test>", "game.getName()"));
            Assertions.assertEquals("getName", machine.evaluate("<test>", "game.getName.name"));
            Assertions.assertEquals(List.of(6, 2), machine.evaluate("<test>", "game.unit.getIds(3).slice()"));
            Assertions.assertEquals(List.of(0, 0), machine.evaluate("<test>", "[Object.keys(game).length, Object.keys(game.unit).length]"));

            String frozen = """
                            [game.isSame, Object.isFrozen(game), Object.isFrozen(game.unit), Object.isFrozen(game.unit.getIds(1))]
                            """;
            String attributes = """
                                (() => {
                                    const found = Object.getOwnPropertyDescriptor(globalThis, 'game');
                                
                                    return [found.writable, found.enumerable, found.configurable];
                                })()
                                """;
            String hostNames = """
                               Object.getOwnPropertyNames(globalThis)
                                     .filter(name => name.includes('.') || name === 'host' || name === 'runtime')
                               """;

            Assertions.assertEquals(List.of(true, true, true, true), machine.evaluate("<test>", frozen));
            Assertions.assertEquals(List.of(false, false, false), machine.evaluate("<test>", attributes));
            Assertions.assertEquals(List.of(), machine.evaluate("<test>", hostNames));
        }
    }

    @Test
    void one_definition_can_be_installed_on_several_machines() throws IOException, ScriptException {
        ScriptApiDefinition definition = new ScriptApiDefinition();
        AtomicInteger calls = new AtomicInteger();

        definition.createNamespace("game").defineFunction("count", 0, call -> calls.incrementAndGet());
        definition.addPrelude("game.js", "globalThis.total = 0; globalThis.add = () => total += game.count();");

        try (ScriptMachine first = createMachine(); ScriptMachine second = createMachine()) {
            ScriptSnapshot snapshot = new ScriptSnapshot();

            definition.install(first);
            definition.install(second);

            Assertions.assertEquals(1, first.evaluate("<test>", "add()"));

            snapshot.capture(first);

            Assertions.assertEquals(2, second.evaluate("<test>", "add()"));

            snapshot.restore(second);

            Assertions.assertEquals(4, second.evaluate("<test>", "add()"));
            Assertions.assertEquals(5, first.evaluate("<test>", "add()"));
        }
    }

    @Test
    void two_definitions_can_be_installed_on_one_machine() throws IOException, ScriptException {
        ScriptApiDefinition other = new ScriptApiDefinition();

        other.createNamespace("map").defineFunction("getWidth", 0, call -> 64);

        try (ScriptMachine machine = createMachine()) {
            createDefinition().install(machine);
            other.install(machine);

            Assertions.assertEquals(64, machine.evaluate("<test>", "map.getWidth()"));
            Assertions.assertEquals("game.getName", machine.evaluate("<test>", "game.getName()"));

            ScriptException exception = Assertions.assertThrows(ScriptException.class, () -> createDefinition().install(machine));

            Assertions.assertEquals("The scripts already have a global game.", exception.findErrorMessage());
        }
    }

    @Test
    void install_should_name_the_prelude_that_fails() throws IOException {
        try (ScriptMachine machine = createMachine()) {
            ScriptApiDefinition definition = new ScriptApiDefinition().addPrelude("broken.js", "function fail() { null.name; }\nfail();");
            ScriptException exception = Assertions.assertThrows(ScriptException.class, () -> definition.install(machine));

            Assertions.assertTrue(exception.getMessage().startsWith("The prelude broken.js failed: TypeError"), exception.getMessage());
            Assertions.assertTrue(exception.getMessage().contains("at fail (broken.js:1"), exception.getMessage());
        }
    }

    @Test
    void an_unexpected_exception_is_an_error_in_a_script_namespace_and_a_trap_in_a_host_namespace() throws IOException, ScriptException {
        ScriptApiDefinition definition = new ScriptApiDefinition();
        ScriptFunction broken = call -> {
            throw Exceptions.newIllegalStateException("no unit");
        };
        ScriptFunction silent = call -> Objects.requireNonNull(null);

        definition.createNamespace("game").defineFunction("break", 0, broken).createNamespace("unit").defineFunction("break", 0, silent);
        definition.createHostNamespace("runtime").createNamespace("inner").defineFunction("break", 0, broken);
        definition.addPrelude("game.js", "{ const inner = host.runtime.inner; globalThis.breakInner = () => inner.break(); }");

        try (ScriptMachine machine = createMachine()) {
            definition.install(machine);

            Assertions.assertEquals("Error: game.break failed: no unit", readMessage(machine, "game.break()"));
            Assertions.assertEquals("Error: game.unit.break failed: java.lang.NullPointerException", readMessage(machine, "game.unit.break()"));

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> readMessage(machine, "breakInner()"));

            Assertions.assertInstanceOf(IllegalStateException.class, trap.getCause());
        }
    }

    @Test
    void a_script_namespace_keeps_refusals_and_traps_for_an_error_or_an_unsupported_result() throws IOException, ScriptException {
        ScriptApiDefinition definition = new ScriptApiDefinition();

        definition.createNamespace("game")
                  .defineFunction("refuse", 0, call -> {
                      throw ScriptRefusalException.newRangeError("no unit").setProperty("code", "noUnit");
                  })
                  .defineFunction("reject", 0, call -> {
                      throw ScriptException.newTypeError("no number");
                  })
                  .defineFunction("fail", 0, call -> {
                      throw Exceptions.newAssertionError("broken");
                  })
                  .defineFunction("getObject", 0, call -> new Object());

        try (ScriptMachine machine = createMachine()) {
            definition.install(machine);

            Assertions.assertEquals("RangeError: no unit", readMessage(machine, "game.refuse()"));
            Assertions.assertEquals("noUnit", machine.evaluate("<test>", "try { game.refuse(); } catch (error) { error.code }"));
            Assertions.assertEquals("TypeError: no number", readMessage(machine, "game.reject()"));

            for (String expression : List.of("game.fail()", "game.getObject()")) {
                Assertions.assertThrows(ScriptTrapException.class, () -> readMessage(machine, expression), expression);
            }
        }
    }

    @Test
    void the_step_limit_in_a_nested_call_of_a_script_namespace_ends_the_call() throws IOException, ScriptException {
        ScriptApiDefinition definition = new ScriptApiDefinition();

        definition.createNamespace("game").defineFunction("spin", 0, call -> {
            try {
                return call.getMachine().evaluate("<spin>", "for (;;) {}");
            } catch (ScriptBudgetException exception) {
                throw Exceptions.newIllegalStateException(exception, "stopped");
            }
        });

        try (ScriptMachine machine = createMachine()) {
            definition.install(machine);
            machine.setBudget(ScriptBudget.ofSteps(100_000));

            Assertions.assertThrows(ScriptBudgetException.class, () -> readMessage(machine, "game.spin()"));
            Assertions.assertEquals(2, machine.evaluate("<test>", "1 + 1"));
        }
    }

    @Test
    void an_unexpected_exception_is_logged_once_for_each_function_and_machine() throws IOException, ScriptException {
        String name = "fail" + Long.toHexString(System.nanoTime());
        AtomicInteger lines = new AtomicInteger();
        ScriptApiDefinition definition = new ScriptApiDefinition();
        LogSink sink = (level, line) -> {
            if (level == LogLevel.ERROR && line.contains("the function game." + name + " failed")) {
                lines.incrementAndGet();
            }
        };

        definition.createNamespace("game").defineFunction(name, 0, call -> {
            throw Exceptions.newIllegalStateException("no unit");
        });

        Logging.addSink(sink);

        try (ScriptMachine first = createMachine(); ScriptMachine second = createMachine()) {
            for (ScriptMachine machine : List.of(first, second)) {
                definition.install(machine);

                readMessage(machine, "game." + name + "()");
                readMessage(machine, "game." + name + "()");
            }
        } finally {
            Logging.removeSink(sink);
        }

        Assertions.assertEquals(2, lines.get());
    }
}

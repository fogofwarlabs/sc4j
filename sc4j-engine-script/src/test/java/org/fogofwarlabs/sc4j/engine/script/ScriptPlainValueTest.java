package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the value rule between host and script: arguments that a host function reads as lists, maps, integers, doubles, strings, booleans,
 * {@link ScriptNull} and {@code null} for {@code undefined}, results of evaluations and calls read the same way, host results and call
 * arguments that become arrays and plain objects, {@code -0} and {@code NaN} kept both ways, the property order of objects, and the refusals
 * of values that are no plain values or nest too deep.
 */
@RequiresWasmtime
final class ScriptPlainValueTest {
    private static final long SEED = 0x5C4A_2026_1206_00BBL;

    private static final int MAXIMUM_DEPTH = 64;

    private static final @NotNull String REFUSAL_PREFIX = "TypeError: hostKeep: argument 0 is not a plain value: it is or holds ";
    private static final @NotNull String OTHER_OBJECT = "an object that is no array or plain object";

    private static @NotNull ScriptMachine createMachine(@NotNull List<@Nullable Object> kept) throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();
        ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());

        try {
            machine.defineFunction("hostKeep", 1, call -> {
                kept.add(call.getPlainValue(0));

                return null;
            });
            machine.evaluate("plain.js", """
                                         function keep(value) { hostKeep(value); }
                                         function nest(depth) { var value = 0; for (var i = 0; i < depth; i++) value = [value]; return value; }
                                         function refusal(make) { try { hostKeep(make()); return 'kept'; } catch (e) { return e.name + ': ' + e.message; } }
                                         """);
        } catch (ScriptException | RuntimeException exception) {
            machine.close();

            throw exception;
        }

        return machine;
    }

    private static @NotNull Object nestLists(int depth, @NotNull Object innermost) {
        Object value = innermost;

        for (int index = 0; index < depth; index++) {
            value = List.of(value);
        }

        return value;
    }

    @Test
    void plain_values_reach_the_host() throws IOException, ScriptException {
        List<Object> kept = new ArrayList<>();

        try (ScriptMachine machine = createMachine(kept)) {
            machine.evaluate("<test>", """
                                       keep(null); keep(true); keep(7); keep(2.5); keep('t\\u00e9xt \\ud83d\\ude00'); keep(-0); keep(NaN);
                                       keep([1, 'a', [false, null], 2147483648]);
                                       keep({ b: 1, 2: 'two', a: { c: null }, 1: 'one' });
                                       keep(Object.assign(Object.create(null), { z: 1 }));
                                       var shared = { s: 1 }; keep([shared, shared]);
                                       keep(undefined); keep();
                                       """);

            Assertions.assertEquals(List.of(ScriptNull.INSTANCE, true, 7, 2.5, "t\u00e9xt \ud83d\ude00", -0.0, Double.NaN), kept.subList(0, 7));
            Assertions.assertEquals(List.of(1, "a", List.of(false, ScriptNull.INSTANCE), 2147483648.0), kept.get(7));
            Assertions.assertEquals(Map.of("1", "one", "2", "two", "b", 1, "a", Map.of("c", ScriptNull.INSTANCE)), kept.get(8));
            Assertions.assertEquals(List.of("1", "2", "b", "a"), new ArrayList<>(((Map<?, ?>) kept.get(8)).keySet()));
            Assertions.assertEquals(Map.of("z", 1), kept.get(9));
            Assertions.assertEquals(List.of(Map.of("s", 1), Map.of("s", 1)), kept.get(10));
            Assertions.assertEquals(Arrays.asList(null, null), kept.subList(11, 13));
        }
    }

    @Test
    void values_that_are_no_plain_values_are_refused_with_a_type_error() throws IOException, ScriptException {
        Map<String, String> refusals = new LinkedHashMap<>();

        refusals.put("[undefined]", "undefined");
        refusals.put("{ u: undefined }", "undefined");
        refusals.put("Symbol('s')", "a symbol");
        refusals.put("10n", "a big integer");
        refusals.put("function () {}", "a function");
        refusals.put("new (class Point {})()", OTHER_OBJECT);
        refusals.put("new Map()", OTHER_OBJECT);
        refusals.put("new Date(0)", OTHER_OBJECT);
        refusals.put("new Uint8Array(2)", OTHER_OBJECT);
        refusals.put("new Proxy({}, {})", OTHER_OBJECT);
        refusals.put("{ get x() { return 1; } }", "a getter or setter");
        refusals.put("[1, , 3]", "an array with a hole");
        refusals.put("(function () { var a = [1]; a.push({ a: a }); return a; })()", "a value that contains itself");
        refusals.put("nest(" + (MAXIMUM_DEPTH + 1) + ')', "arrays or objects nested deeper than 64 levels");

        List<Object> kept = new ArrayList<>();

        try (ScriptMachine machine = createMachine(kept)) {
            for (Map.Entry<String, String> refusal : refusals.entrySet()) {
                Assertions.assertEquals(REFUSAL_PREFIX + refusal.getValue(), machine.evaluate("<test>", "refusal(() => (" + refusal.getKey() + "))"),
                                        refusal.getKey());
            }

            Assertions.assertEquals("kept", machine.evaluate("<test>", "refusal(() => nest(" + MAXIMUM_DEPTH + "))"));
            Assertions.assertEquals(List.of(nestLists(MAXIMUM_DEPTH, 0)), kept);
        }
    }

    @Test
    void reading_runs_no_script_code() throws IOException, ScriptException {
        List<Object> kept = new ArrayList<>();

        try (ScriptMachine machine = createMachine(kept)) {
            String script = "var touched = false; refusal(() => ({ get x() { touched = true; return 1; } })); touched";

            Assertions.assertEquals(Boolean.FALSE, machine.evaluate("<test>", script));
            Assertions.assertTrue(kept.isEmpty());
        }
    }

    @Test
    void host_results_become_arrays_and_plain_objects() throws IOException, ScriptException {
        Map<String, Object> object = new LinkedHashMap<>();

        object.put("b", 1);
        object.put("a", ScriptNull.INSTANCE);
        object.put("__proto__", "own");

        try (ScriptMachine machine = createMachine(new ArrayList<>())) {
            machine.defineFunction("hostList", 0, call -> List.of(1, "a", List.of(true), ScriptNull.INSTANCE, 1L << 40));
            machine.defineFunction("hostMap", 0, call -> object);
            machine.defineFunction("hostInts", 0, call -> new int[] { 1, 2 });
            machine.defineFunction("hostDoubles", 0, call -> new double[] { -0.0, Double.NaN, 1.5 });

            Assertions.assertEquals("[1,\"a\",[true],null,1099511627776]", machine.evaluate("<test>", "JSON.stringify(hostList())"));
            Assertions.assertEquals("b,a,__proto__,true,true,own,true",
                                    machine.evaluate("<test>", "var m = hostMap(); [Object.keys(m).join(), Object.getPrototypeOf(m) === Object.prototype, " +
                                                               "Object.prototype.hasOwnProperty.call(m, '__proto__'), m['__proto__'], m.a === null].join()"));
            Assertions.assertEquals("[1,2]", machine.evaluate("<test>", "JSON.stringify(hostInts())"));
            Assertions.assertEquals("true,true,true,1.5",
                                    machine.evaluate("<test>", "var d = hostDoubles(); [Array.isArray(d), Object.is(d[0], -0), Number.isNaN(d[1]), d[2]].join()"));
        }
    }

    @Test
    void the_null_result_is_null_and_a_null_result_undefined() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(new ArrayList<>())) {
            machine.defineFunction("hostNull", 0, call -> ScriptNull.INSTANCE);
            machine.defineFunction("hostUndefined", 0, call -> null);
            machine.evaluate("describe.js", "function describe(value) { return value === null ? 'null' : typeof value; }");

            Assertions.assertEquals("null,undefined", machine.evaluate("<test>", "[describe(hostNull()), describe(hostUndefined())].join()"));
            Assertions.assertEquals("null", machine.call("describe", ScriptNull.INSTANCE));
            Assertions.assertEquals("undefined", machine.call("describe", (Object) null));
        }
    }

    @Test
    void call_takes_plain_values_as_arguments() throws IOException, ScriptException {
        List<Object> kept = new ArrayList<>();

        try (ScriptMachine machine = createMachine(kept)) {
            machine.evaluate("describe.js", "function describe(value) { return JSON.stringify(value); }");

            Assertions.assertEquals("[1,{\"k\":\"v\"}]", machine.call("describe", List.of(1, Map.of("k", "v"))));
            Assertions.assertEquals("[1,2,3]", machine.call("describe", (Object) new int[] { 1, 2, 3 }));

            machine.call("keep", (Object) new double[] { -0.0, Double.NaN });
            machine.call("keep", nestLists(MAXIMUM_DEPTH, 0));

            Assertions.assertEquals(List.of(List.of(-0.0, Double.NaN), nestLists(MAXIMUM_DEPTH, 0)), kept);
        }
    }

    @Test
    void results_of_evaluations_and_calls_follow_the_value_rule() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(new ArrayList<>())) {
            machine.evaluate("identity.js", "function identity(value) { return value; } function makeMap() { return new Map(); }");

            Assertions.assertNull(machine.evaluate("<test>", "undefined"));
            Assertions.assertSame(ScriptNull.INSTANCE, machine.evaluate("<test>", "null"));
            Assertions.assertEquals(7, machine.evaluate("<test>", "7"));
            Assertions.assertEquals(7, machine.evaluate("<test>", "14 / 2"));
            Assertions.assertEquals(2147483648.0, machine.evaluate("<test>", "2147483648"));
            Assertions.assertEquals(-0.0, machine.evaluate("<test>", "-0"));
            Assertions.assertEquals(List.of(1, Map.of("k", "v")), machine.evaluate("<test>", "[1, { k: 'v' }]"));
            Assertions.assertEquals(Map.of("a", ScriptNull.INSTANCE), machine.call("identity", Map.of("a", ScriptNull.INSTANCE)));
            Assertions.assertNull(machine.call("identity", (Object) null));

            ScriptException evaluated = Assertions.assertThrows(ScriptException.class, () -> machine.evaluate("<test>", "(function () {})"));
            ScriptException called = Assertions.assertThrows(ScriptException.class, () -> machine.call("makeMap"));

            Assertions.assertEquals("TypeError", evaluated.getErrorName());
            Assertions.assertEquals("TypeError", called.getErrorName());
            Assertions.assertTrue(machine.isUsable());
        }
    }

    @Test
    void run_drops_a_completion_value_that_is_no_plain_value() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(new ArrayList<>())) {
            machine.run("loaded.js", "var loaded = 1; var later; later = function () { return loaded + 1; };");

            Assertions.assertEquals(2, machine.evaluate("<test>", "later()"));

            ScriptException thrown = Assertions.assertThrows(ScriptException.class, () -> machine.run("<test>", "null.x"));

            Assertions.assertEquals("TypeError", thrown.getErrorName());
            Assertions.assertTrue(machine.isUsable());
        }
    }

    @Test
    void host_values_that_scripts_cannot_take_are_refused() throws IOException, ScriptException {
        List<Object> self = new ArrayList<>();

        self.add(self);

        try (ScriptMachine machine = createMachine(new ArrayList<>())) {
            machine.evaluate("describe.js", "function describe(value) { return JSON.stringify(value); }");
            machine.defineFunction("hostBad", 0, call -> List.of(new Object()));

            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.call("describe", List.of(new Object())));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.call("describe", Arrays.asList(1, null)));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.call("describe", Map.of(1, "one")));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.call("describe", self));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.call("describe", nestLists(MAXIMUM_DEPTH + 1, 0)));

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.evaluate("<test>", "hostBad()"));

            Assertions.assertInstanceOf(IllegalArgumentException.class, trap.getCause());
            Assertions.assertTrue(machine.isUsable());
        }
    }
}

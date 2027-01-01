package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Tests the calls of a script machine: values between host and script, errors and their stacks, host functions, nested calls and deep
 * recursions, handles of host objects, the clock and the random generator of the settings, and canonical NaN bits.
 */
@RequiresWasmtime
final class ScriptMachineTest {
    private static final long SEED = 0x5C4A_2026_1206_00B7L;
    private static final long DATE_NOW = 1_767_225_600_000L;
    private static final long RANDOM_SEED = 0x5C4A_2026_1207_0001L;

    private static final long CANONICAL_NAN_BITS = 0x7FF8_0000_0000_0000L;
    private static final long NEGATIVE_PAYLOAD_NAN_BITS = 0xFFF8_0000_0000_0001L;

    // Recursions through script frames, built-in functions, accessors, proxies, generators, constructors, the C recursion of the parsers and
    // the C recursion over nested arrays. The nested structures need the largest memory limit.
    private static final @NotNull List<@NotNull String> DEEP_RECURSIONS = List.of(
            "function deep(n) { return n === 0 ? 0 : 1 + deep(n - 1); } deep(1e7)",
            "function viaMap(n) { return n === 0 ? 0 : [n].map(function (v) { return 1 + viaMap(v - 1); })[0]; } viaMap(1e7)",
            "function viaSort(n) { var r = 0; [n, 0].sort(function (a, b) { if (r === 0) r = 1 + viaSort(n - 1); return a - b; }); return r; } " +
            "viaSort(1e7)",
            "function viaReflect(n) { return n === 0 ? 0 : 1 + Reflect.apply(viaReflect, null, [n - 1]); } viaReflect(1e7)",
            "var o = { get x() { return 1 + o.x; } }; o.x",
            "var v = {}; v.valueOf = function () { return v * 1; }; v * 1",
            "var p = new Proxy({}, { get: function (t, k) { return p[k]; } }); p.x",
            "function* g(n) { if (n > 0) yield* g(n - 1); yield n; } [...g(1e6)].length",
            "function C(n) { if (n > 0) new C(n - 1); } new C(1e7)",
            "JSON.parse('['.repeat(2e6) + ']'.repeat(2e6)).length",
            "eval('('.repeat(1e6) + '1' + ')'.repeat(1e6))",
            "eval('{'.repeat(1e6) + '}'.repeat(1e6))",
            "var a = []; for (var i = 0; i < 1e6; i++) a = [a]; String(a).length",
            "var a = [0]; for (var i = 0; i < 1e6; i++) a = [a]; a.flat(Infinity).length"
    );

    // 10,000 nested calls of a plain function, a function with locals, a method, a constructor, an arrow function, calls through built-in
    // functions, a getter, a generator and a host function; 10,000 nested levels of JSON, of parentheses in eval and of arrays.
    private static final @NotNull List<@NotNull String> NESTED_CALLS = List.of(
            "function plain(n) { return n === 0 ? 0 : 1 + plain(n - 1); } plain(10000)",
            "function locals(n, a, b) { var c = a + b; let d = c * 2; const e = d - a; return n === 0 ? 0 : 1 + locals(n - 1, e, d); } " +
            "locals(10000, 1, 2)",
            "var walker = { down: function (n) { return n === 0 ? 0 : 1 + this.down(n - 1); } }; walker.down(10000)",
            "class Level { constructor(n) { this.depth = n === 0 ? 0 : 1 + new Level(n - 1).depth; } } new Level(10000).depth",
            "const arrow = (n) => n === 0 ? 0 : 1 + arrow(n - 1); arrow(10000)",
            "function viaMap(n) { return n === 0 ? 0 : [n].map(function (v) { return 1 + viaMap(v - 1); })[0]; } viaMap(10000)",
            "function viaSort(n) { var r = 0; if (n === 0) return 0; [n, 0].sort(function (a, b) { if (r === 0) r = 1 + viaSort(n - 1); " +
            "return a - b; }); return r; } viaSort(10000)",
            "function viaApply(n) { return n === 0 ? 0 : 1 + Reflect.apply(viaApply, null, [n - 1]); } viaApply(10000)",
            "function viaText(n) { return n === 0 ? 0 : 1 + Number('x'.replace('x', function () { return viaText(n - 1); })); } viaText(10000)",
            "function make(n) { return { get x() { return n === 0 ? 0 : 1 + make(n - 1).x; } }; } make(10000).x",
            "function* g(n) { if (n > 0) yield* g(n - 1); yield n; } [...g(10000)].length - 1",
            "function viaHost(n) { return n === 0 ? 0 : 1 + hostNested(n - 1); } viaHost(10000)",
            "JSON.parse('['.repeat(10000) + ']'.repeat(10000)).length * 10000",
            "eval('('.repeat(10000) + '10000' + ')'.repeat(10000))",
            "var a = []; for (var i = 0; i < 10000; i++) a = [a]; (JSON.stringify(a).length - 2) / 2"
    );

    /**
     * Represents a host object of the handle tests.
     */
    private static final class Marker {
        private final int id;

        private Marker(int id) {
            this.id = id;
        }
    }

    /**
     * Writes a marker as its id.
     */
    private static final class MarkerCodec implements ScriptHandleCodec<Marker> {
        /**
         * Writes a reference to a host object.
         *
         * @param writer the writer of the snapshot
         * @param object the host object
         */
        @Override
        public void writeObject(@NotNull StateSnapshotWriter writer, @NotNull Marker object) {
            writer.writeInt(object.id);
        }

        /**
         * Reads a reference that {@link #writeObject} wrote.
         *
         * @param reader the reader of the snapshot
         * @return the host object of the reading game
         * @throws IOException if the snapshot ends early or the reference names no object of the reading game
         */
        @Override
        public @NotNull Marker readObject(@NotNull StateSnapshotReader reader) throws IOException {
            return new Marker(reader.readInt());
        }
    }

    private static @NotNull ScriptMachine createMachine() throws IOException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        return runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }


    @Test
    void evaluate_returns_host_values() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            Assertions.assertEquals(3, machine.evaluate("<test>", "1 + 2"));
            Assertions.assertEquals(1.5, machine.evaluate("<test>", "3 / 2"));
            Assertions.assertEquals(Boolean.TRUE, machine.evaluate("<test>", "1 < 2"));
            Assertions.assertEquals("text", machine.evaluate("<test>", "'te' + 'xt'"));
            Assertions.assertNull(machine.evaluate("<test>", "undefined"));
            Assertions.assertSame(ScriptNull.INSTANCE, machine.evaluate("<test>", "null"));
            Assertions.assertEquals(List.of(1, 2), machine.evaluate("<test>", "[1, 2]"));
        }
    }

    @Test
    void call_passes_host_values() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("echo.js", "function echo(value) { return typeof value + ':' + value; }");

            Assertions.assertEquals("number:7", machine.call("echo", 7));
            Assertions.assertEquals("number:2.5", machine.call("echo", 2.5));
            Assertions.assertEquals("number:1099511627776", machine.call("echo", 1L << 40));
            Assertions.assertEquals("boolean:true", machine.call("echo", true));
            Assertions.assertEquals("string:host", machine.call("echo", "host"));
            Assertions.assertEquals("undefined:undefined", machine.call("echo", (Object) null));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.call("echo", new Object()));
        }
    }

    @Test
    void thrown_error_becomes_a_script_exception_with_its_stack() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("fail.js", "function fail() { throw new TypeError('bad value'); }");

            ScriptException exception = Assertions.assertThrows(ScriptException.class, () -> machine.call("fail"));

            Assertions.assertEquals("TypeError: bad value", exception.getMessage());
            Assertions.assertNotNull(exception.findScriptStack());
            Assertions.assertTrue(exception.findScriptStack().contains("fail.js"), exception.findScriptStack());
            Assertions.assertThrows(ScriptException.class, () -> machine.evaluate("broken.js", "function ("));
            Assertions.assertThrows(ScriptException.class, () -> machine.call("missing"));
        }
    }

    @Test
    void thrown_value_that_is_no_object_has_the_stack_of_its_throw() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostStack", 1, call -> call.findThrownStack(0));
            machine.evaluate("throw.js", "function fail(value) {\n    throw value;\n}\n" +
                                         "function report(value) { try { fail(value); } catch (e) { return hostStack(e); } }");

            ScriptException exception = Assertions.assertThrows(ScriptException.class, () -> machine.call("fail", "plain"));
            String reported = String.valueOf(machine.call("report", 7));

            Assertions.assertEquals("plain", exception.getMessage());
            Assertions.assertNotNull(exception.findScriptStack());
            Assertions.assertTrue(exception.findScriptStack().startsWith("    at fail (throw.js:2:"), exception.findScriptStack());
            Assertions.assertTrue(reported.startsWith("    at fail (throw.js:2:") && reported.contains("at report (throw.js:4:"), reported);
            Assertions.assertNull(machine.evaluate("<test>", "try { fail(8); } catch (e) { hostStack(7) }"));
        }
    }

    @Test
    void non_ascii_names_name_their_own_globals() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("names.js", "globalThis['\u00c3\u00a9'] = function () { return 'other'; }; " +
                                         "var \u00e9 = function () { return 'own'; }; globalThis['\u00c3\u00bc'] = 1;");
            machine.defineFunction("\u00fc", 0, call -> "host");

            Assertions.assertEquals("own", machine.call("\u00e9"));
            Assertions.assertEquals("other", machine.evaluate("<test>", "globalThis['\u00c3\u00a9']()"));
            Assertions.assertEquals("host,1", machine.evaluate("<test>", "\u00fc() + ',' + globalThis['\u00c3\u00bc']"));
        }
    }

    @Test
    void host_function_takes_arguments_and_returns_values() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostSum", 2, call -> call.getInt(0) + call.getInt(1));
            machine.defineFunction("hostUpper", 1, call -> call.getString(0).toUpperCase(Locale.ROOT));
            machine.defineFunction("hostShape", 3, call -> call.getArgumentCount() + ":" + call.isUndefined(2) + ":" + call.isNull(1) + ":" +
                                                           call.getBoolean(0) + ":" + call.getFunctionName());

            Assertions.assertEquals(5, machine.evaluate("<test>", "hostSum(2, 3)"));
            Assertions.assertEquals(2, machine.evaluate("<test>", "hostSum.length"));
            Assertions.assertEquals("ABC", machine.evaluate("<test>", "hostUpper('abc')"));
            Assertions.assertEquals("2:true:true:true:hostShape", machine.evaluate("<test>", "hostShape(true, null)"));

            ScriptException exception = Assertions.assertThrows(ScriptException.class, () -> machine.evaluate("<test>", "hostSum(1.5, 2)"));

            Assertions.assertTrue(exception.getMessage().contains("hostSum: argument 0 is not an integer"), exception.getMessage());
        }
    }

    @Test
    void host_function_error_is_catchable_in_the_script() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostRefuse", 0, call -> {
                throw new ScriptException("refused");
            });

            Assertions.assertEquals("caught refused", machine.evaluate("<test>", "try { hostRefuse(); } catch (e) { 'caught ' + e.message }"));
        }
    }

    @Test
    void host_function_error_keeps_its_whole_message() throws IOException, ScriptException {
        String message = "refused ".repeat(40) + "\u00e9\0end";

        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostRefuse", 0, call -> {
                throw new ScriptException(message);
            });

            Assertions.assertEquals(message, machine.evaluate("<test>", "try { hostRefuse(); } catch (e) { e.message }"));
            Assertions.assertEquals(Boolean.TRUE, machine.evaluate("<test>", "try { hostRefuse(); } catch (e) { e instanceof Error }"));
        }
    }

    @Test
    void host_function_failure_traps_the_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostCrash", 0, call -> {
                throw Exceptions.newIllegalStateException("The host is broken");
            });

            long stateHash = ScriptFrameScenario.computeStateHash(machine);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class,
                                                               () -> machine.evaluate("<test>", "var x = 1; try { hostCrash(); } catch (e) { 'caught' }"));

            Assertions.assertFalse(trap.isOutOfFuel());
            Assertions.assertTrue(trap.isRecovered());
            Assertions.assertInstanceOf(IllegalStateException.class, trap.getCause());
            Assertions.assertEquals(stateHash, ScriptFrameScenario.computeStateHash(machine));
            Assertions.assertEquals("undefined", machine.evaluate("<test>", "typeof x"));
        }
    }

    @Test
    void host_function_calls_the_machine_again() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("double.js", "function double(value) { return value * 2; }");
            machine.defineFunction("hostDouble", 1, call -> call.getMachine().call("double", call.getInt(0)));

            Assertions.assertEquals(42, machine.evaluate("<test>", "hostDouble(21)"));
            Assertions.assertEquals("42,84", machine.evaluate("<test>", "[hostDouble(21), hostDouble(hostDouble(21))].join()"));
        }
    }

    @Test
    void nested_call_leaves_the_pending_jobs_to_the_outer_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostCallsBack", 0, call -> call.getMachine().evaluate("<nested>", "1"));

            Assertions.assertEquals(0, machine.evaluate("<test>", "var x = 0; Promise.resolve().then(() => { x = 1; }); hostCallsBack(); x"));
            Assertions.assertEquals(1, machine.evaluate("<test>", "x"));
        }
    }

    @Test
    void machine_refuses_state_changes_during_a_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);

            machine.defineFunction("hostRestore", 0, call -> {
                call.getMachine().restoreSnapshot(snapshot);

                return null;
            });

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.evaluate("<test>", "hostRestore()"));

            Assertions.assertInstanceOf(IllegalStateException.class, trap.getCause());
            Assertions.assertTrue(machine.isUsable());
        }
    }

    @Test
    void handles_name_host_objects() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptHandles<Marker> markers = machine.createHandles(new MarkerCodec());

            machine.defineFunction("hostMarker", 1, call -> call.getObject(0, markers).id);

            Marker first = new Marker(7);
            int handle = markers.addObject(first);

            Assertions.assertTrue(handle > ScriptHandles.NO_HANDLE);
            Assertions.assertEquals(7, machine.evaluate("<test>", "hostMarker(" + handle + ")"));

            markers.removeObject(first);

            ScriptException exception = Assertions.assertThrows(ScriptException.class,
                                                                () -> machine.evaluate("<test>", "hostMarker(" + handle + ")"));

            Assertions.assertTrue(exception.getMessage().contains("not a handle of a live object"), exception.getMessage());

            int second = markers.addObject(new Marker(9));

            Assertions.assertNotEquals(handle, second);
            Assertions.assertEquals(9, machine.evaluate("<test>", "hostMarker(" + second + ")"));
        }
    }

    @Test
    void deep_recursion_ends_with_a_range_error() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();
        ScriptMachineSettings settings = new ScriptMachineSettings.Builder(SEED).setMemoryLimit(ScriptMachineSettings.MAXIMUM_MEMORY_LIMIT).build();

        try (ScriptMachine machine = runtime.createMachine(settings)) {
            machine.defineFunction("hostNested", 1, call -> {
                try {
                    return call.getMachine().call("viaHost", call.getInt(0));
                } catch (ScriptException exception) {
                    return exception.getMessage();
                }
            });

            for (String recursion : DEEP_RECURSIONS) {
                Assertions.assertEquals("RangeError", machine.evaluate("deep.js", "try { " + recursion + " } catch (e) { e.name }"), recursion);
            }

            Object nested = machine.evaluate("host.js", "function viaHost(n) { return n === 0 ? 0 : 1 + hostNested(n - 1); } " +
                                                        "viaHost(10000000)");

            Assertions.assertTrue(String.valueOf(nested).endsWith("Maximum call stack size exceeded"), String.valueOf(nested));
            Assertions.assertEquals(1000, machine.evaluate("<test>", "function deep(n) { return n === 0 ? 0 : 1 + deep(n - 1); } deep(1000)"));
        }
    }

    @Test
    void ten_thousand_nested_calls_run() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostNested", 1, call -> call.getMachine().call("viaHost", call.getInt(0)));

            for (String calls : NESTED_CALLS) {
                Assertions.assertEquals(10000, machine.evaluate("nested.js", "{ " + calls + " }"), calls);
            }
        }
    }

    @Test
    void clock_and_random_come_from_the_settings() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();
        DeterministicRandom random = PcgRandom.factory().create(RANDOM_SEED);
        DeterministicRandom reference = PcgRandom.factory().create(RANDOM_SEED);
        ScriptMachineSettings settings = new ScriptMachineSettings.Builder(SEED).setClock(() -> DATE_NOW).setRandom(random).build();

        random.setActive(true);
        reference.setActive(true);

        long high = reference.next();
        long low = reference.next();
        double expected = (high << 21 | low >>> 10) / 0x1p52;

        try (ScriptMachine machine = runtime.createMachine(settings)) {
            Assertions.assertEquals((double) DATE_NOW, machine.evaluate("<test>", "Date.now()"));
            Assertions.assertEquals("2026-01-01T00:00:00.000Z", machine.evaluate("<test>", "new Date().toISOString()"));
            Assertions.assertEquals(expected, machine.evaluate("<test>", "Math.random()"));
            Assertions.assertEquals(reference.saveState(), random.saveState());

            random.setActive(false);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.evaluate("<test>", "Math.random()"));

            Assertions.assertInstanceOf(IllegalStateException.class, trap.getCause());
        }
    }

    @Test
    void own_random_generator_follows_the_seed() throws IOException, ScriptException {
        try (ScriptMachine first = createMachine();
             ScriptMachine second = createMachine()) {
            Object firstValues = first.evaluate("<test>", "[Math.random(), Math.random(), Math.random()].join()");
            Object secondValues = second.evaluate("<test>", "[Math.random(), Math.random(), Math.random()].join()");

            Assertions.assertEquals(firstValues, secondValues);
        }
    }

    @Test
    void nan_crosses_the_host_boundary_canonical() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("bits.js", "function bits(value) { const a = new Float64Array([value]); " +
                                        "return new BigUint64Array(a.buffer)[0].toString(16); }");

            Assertions.assertEquals(Long.toHexString(CANONICAL_NAN_BITS), machine.call("bits", Double.longBitsToDouble(NEGATIVE_PAYLOAD_NAN_BITS)));

            machine.evaluate("identity.js", "function identity(value) { return value; }");

            Object passed = machine.call("identity", Double.longBitsToDouble(NEGATIVE_PAYLOAD_NAN_BITS));

            Assertions.assertInstanceOf(Double.class, passed);
            Assertions.assertEquals(CANONICAL_NAN_BITS, Double.doubleToRawLongBits((Double) passed));

            Object result = machine.evaluate("<test>", "0 / 0");

            Assertions.assertInstanceOf(Double.class, result);
            Assertions.assertEquals(CANONICAL_NAN_BITS, Double.doubleToRawLongBits((Double) result));
        }
    }

    @Test
    void host_functions_are_limited_to_the_index_range() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        try (ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setRecoveryPointPerCall(false).build())) {
            for (int index = 0; index <= Short.MAX_VALUE; index++) {
                machine.defineFunction("host" + index, 0, call -> null);
            }

            Assertions.assertEquals("function", machine.evaluate("<test>", "typeof host" + Short.MAX_VALUE));
            Assertions.assertNull(machine.evaluate("<test>", "host" + Short.MAX_VALUE + "()"));
            Assertions.assertThrows(IllegalStateException.class, () -> machine.defineFunction("hostOver", 0, call -> null));
        }
    }

    @Test
    void closed_machine_refuses_calls() throws IOException {
        ScriptMachine machine = createMachine();

        machine.close();
        machine.close();

        Assertions.assertThrows(IllegalStateException.class, () -> machine.evaluate("<test>", "1"));
    }
}

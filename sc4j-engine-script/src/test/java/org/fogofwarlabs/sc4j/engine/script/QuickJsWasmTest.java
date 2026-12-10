package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.engine.script.wasmtime.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;
import java.util.function.LongSupplier;

/**
 * Tests the QuickJS build directly on wasmtime, without a script machine: its imports and exports, its host hooks and limits, the
 * determinism of its memory and the canonical NaN of every float store.
 */
@RequiresWasmtime
final class QuickJsWasmTest {
    private static final long SEED = 0x5C4A_2026_1206_0001L;
    private static final long OTHER_SEED = 0x5C4A_2026_1206_0002L;
    private static final long NO_MEMORY_LIMIT = 0;

    private static final long FIRST_RANDOM_BITS = 0x0123_4567_89AB_CDEFL;
    private static final long RANDOM_BITS_STEP = 0x9E37_79B9_7F4A_7C15L;

    private static final int STACK_SIZE = 18688 * 1024;

    private static final @NotNull Map<@NotNull String, @NotNull String> CANONICAL_NAN_BITS = Map.of("f16", "7e00",
                                                                                                    "f32", "7fc00000",
                                                                                                    "f64", "7ff8000000000000");

    // 3 float types, each with 17 typed-array stores and 2 DataView byte orders, each store with 9 NaN sources (nan-stores.js).
    private static final int NAN_STORE_CHECKS = 3 * (17 + 2) * 9;

    private static @Nullable WasmtimeEngine engine;
    private static @Nullable WasmtimeModule module;

    @BeforeAll
    static void compileModule() throws IOException {
        WasmtimeLibrary library = ScriptTestResources.requireWasmtimeLibrary();

        engine = new WasmtimeEngine(library);
        module = engine.compileModule(ScriptTestResources.readQuickJsWasm());
    }

    @AfterAll
    static void closeEngine() {
        if (module != null) {
            module.close();
        }

        if (engine != null) {
            engine.close();
        }
    }

    private static @NotNull WasmtimeModule getModule() {
        return Objects.requireNonNull(module);
    }

    private static @NotNull QuickJsWasmScenario newMachine(long seed) {
        return new QuickJsWasmScenario(getModule(), seed, NO_MEMORY_LIMIT, newRandom());
    }

    private static @NotNull LongSupplier newRandom() {
        long[] next = {FIRST_RANDOM_BITS};

        return () -> {
            long bits = next[0];

            next[0] += RANDOM_BITS_STEP;

            return bits;
        };
    }


    @Test
    void imports_are_the_host_functions_and_the_wasi_stubs() {
        Map<String, String> imports = new TreeMap<>();

        for (WasmtimeImport hostImport : getModule().getImports()) {
            String name = hostImport.getModuleName() + '.' + hostImport.getName();

            imports.put(name, hostImport.getParameterTypes() + " -> " + hostImport.getResultTypes());
        }

        Map<String, String> expected = new TreeMap<>();

        expected.put("sc4j.call_function", "[I32, I64, I32, I32] -> [I64]");
        expected.put("sc4j.date_now", "[] -> [I64]");
        expected.put("sc4j.interrupt", "[I64] -> [I32]");
        expected.put("sc4j.next_random", "[] -> [I64]");
        expected.put("wasi_snapshot_preview1.clock_time_get", "[I32, I64, I32] -> [I32]");
        expected.put("wasi_snapshot_preview1.fd_close", "[I32] -> [I32]");
        expected.put("wasi_snapshot_preview1.fd_fdstat_get", "[I32, I32] -> [I32]");
        expected.put("wasi_snapshot_preview1.fd_seek", "[I32, I64, I32, I32] -> [I32]");
        expected.put("wasi_snapshot_preview1.fd_write", "[I32, I32, I32, I32] -> [I32]");

        Assertions.assertEquals(expected, imports);
    }

    @Test
    void module_exports_the_entry_points_and_the_stack_bounds() {
        try (QuickJsWasmScenario machine = newMachine(SEED)) {
            WasmtimeInstance instance = machine.getInstance();

            for (String name : List.of("sc4j_init", "sc4j_malloc", "sc4j_free", "sc4j_dup_value", "sc4j_free_value", "sc4j_new_string",
                                       "sc4j_to_string", "sc4j_free_string", "sc4j_new_object", "sc4j_new_array", "sc4j_get_global",
                                       "sc4j_get_property", "sc4j_set_property", "sc4j_get_index", "sc4j_set_index", "sc4j_eval", "sc4j_call",
                                       "sc4j_take_exception", "sc4j_new_function", "sc4j_is_uncatchable", "sc4j_throw_error",
                                       "sc4j_throw_value", "sc4j_run_gc", "sc4j_run_pending_jobs", "sc4j_reset_steps", "sc4j_get_steps",
                                       "sc4j_write_plain_value", "sc4j_read_plain_value")) {
                Assertions.assertDoesNotThrow(() -> instance.getFunction(name), name);
            }

            Assertions.assertEquals(0, instance.getGlobal("__stack_low").getValue());
            Assertions.assertEquals(STACK_SIZE, instance.getGlobal("__stack_high").getValue());
            Assertions.assertEquals(STACK_SIZE, instance.getGlobal("__stack_pointer").getValue());

            machine.evaluate("[1, 2, 3].map((value) => value * 2).join()");

            Assertions.assertEquals(STACK_SIZE, instance.getGlobal("__stack_pointer").getValue());
        }
    }

    @Test
    void nan_reads_back_canonical_through_every_store() throws IOException {
        String script = ScriptTestResources.readScript("nan-stores.js");

        try (QuickJsWasmScenario machine = newMachine(SEED)) {
            String[] lines = machine.evaluate(script).split(";");

            Assertions.assertEquals(NAN_STORE_CHECKS, lines.length);

            for (String line : lines) {
                String type = line.substring(0, line.indexOf(' '));
                String bits = line.substring(line.indexOf(" = ") + 3);

                Assertions.assertEquals(CANONICAL_NAN_BITS.get(type), bits, line);
            }
        }
    }

    @Test
    void math_random_comes_from_the_host() {
        try (QuickJsWasmScenario machine = newMachine(SEED)) {
            String[] values = machine.evaluate("[Math.random(), Math.random()].join(' ')").split(" ");

            LongSupplier random = newRandom();

            for (String value : values) {
                double expected = Double.longBitsToDouble(0x3FF0_0000_0000_0000L | random.getAsLong() >>> 12) - 1.0;

                Assertions.assertEquals(expected, Double.parseDouble(value));
            }

            Assertions.assertEquals(2, values.length);
        }
    }

    @Test
    void clock_comes_from_the_host() {
        try (QuickJsWasmScenario machine = newMachine(SEED)) {
            String clock = machine.evaluate("[Date.now(), new Date().getTime(), new Date().toISOString(), new Date().getTimezoneOffset()].join()");
            long now = QuickJsWasmScenario.DATE_NOW;

            Assertions.assertEquals(now + "," + now + ",2026-01-01T00:00:00.000Z,0", clock);
        }
    }

    @Test
    void same_seed_gives_the_same_memory() {
        String script = """
                        const map = new Map();
                        for (let index = 0; index < 500; index++) {
                            map.set({ index }, "value " + index + " " + Math.random());
                        }
                        globalThis.kept = [map, new Set(["a", "b", 1.5, NaN, Symbol("c")]), new WeakMap([[{}, 1]]), /a+b/g.exec("xaab")];
                        JSON.stringify([...map.values()].slice(0, 3))
                        """;

        try (QuickJsWasmScenario first = newMachine(SEED);
             QuickJsWasmScenario second = newMachine(SEED);
             QuickJsWasmScenario other = newMachine(OTHER_SEED)) {
            Assertions.assertEquals(first.evaluate(script), second.evaluate(script));

            other.evaluate(script);

            byte[] firstMemory = first.copyMemory();
            byte[] secondMemory = second.copyMemory();

            Assertions.assertEquals(-1, Arrays.mismatch(firstMemory, secondMemory), "first differing byte");
            Assertions.assertNotEquals(-1, Arrays.mismatch(firstMemory, other.copyMemory()), "another seed gives the same memory");
        }
    }

    @Test
    void eval_runs_the_pending_jobs() {
        try (QuickJsWasmScenario machine = newMachine(SEED)) {
            machine.evaluate("globalThis.state = 'pending'; Promise.resolve().then(() => { globalThis.state = 'done'; }); undefined");

            Assertions.assertEquals("done", machine.evaluate("state"));
        }
    }

    @Test
    void interrupt_ends_a_running_script() {
        try (QuickJsWasmScenario machine = newMachine(SEED)) {
            machine.interruptAfter(3);

            Assertions.assertEquals("InternalError: interrupted", machine.evaluateThrown("for (;;) {}"));

            machine.interruptAfter(Long.MAX_VALUE);

            Assertions.assertEquals("2", machine.evaluate("1 + 1"));
        }
    }

    @Test
    void memory_limit_stops_a_large_allocation() {
        long limit = 16L * 1024 * 1024;

        // Running out of memory is uncatchable: the catch block does not run.
        String script = """
                        try {
                            new ArrayBuffer(64 * 1024 * 1024).byteLength;
                        } catch (error) {
                            "caught";
                        }
                        """;

        try (QuickJsWasmScenario machine = new QuickJsWasmScenario(getModule(), SEED, limit, newRandom())) {
            Assertions.assertEquals("InternalError: out of memory", machine.evaluateThrown(script));
            Assertions.assertTrue(machine.copyMemory().length < 2 * limit, "the memory grew past the limit");
            Assertions.assertEquals("2", machine.evaluate("1 + 1"));
        }
    }
}

package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the budget of a script machine: the step limit ends a call cleanly at the same step on machines whose heaps took different paths,
 * and the steps count the code that runs; the soft fuel limit ends a call cleanly at the same point on every machine, even a call that
 * catches every error or meets the limit in a nested call of a host function, as running out of memory does, which no catch stops either;
 * the hard limit traps a call that runs long without a check of the soft limit, also without a soft limit, and a nested call that traps
 * traps its caller at once; a trap returns the machine to its recovery point, after which it runs as a clean machine; without a recovery
 * point the machine waits for a restored snapshot.
 */
@RequiresWasmtime
final class ScriptMachineBudgetTest {
    private static final long SEED = 0x5C4A_2026_1206_00B6L;

    private static final long SOFT_FUEL_LIMIT = 100_000_000L;
    private static final long HARD_FUEL_LIMIT = 1_000_000_000L;
    private static final int SMALL_MEMORY_LIMIT = 4 * 1024 * 1024;

    private static final long STEP_LIMIT = 1_000_000L;
    private static final long STEP_CHECK_INTERVAL = 10_000L;
    private static final @NotNull String STEP_LIMIT_MESSAGE = "The call reached its step limit";
    private static final int LOOP_STEP = 1000;

    private static final @NotNull String BUDGET_SCRIPT = """
                                                         function spin() { try { while (true) {} } catch (x) { return 'caught ' + x; } }
                                                         function churn() {
                                                             var a = [];
                                                             try {
                                                                 while (true) { a.push({ i: a.length, s: 'x' + a.length }); if (a.length > 1000) a = []; }
                                                             } catch (x) {
                                                                 return 'caught ' + x;
                                                             }
                                                         }
                                                         function flood() { var a = new Float64Array(1000000); var n = 0; while (true) a.fill(n++); }
                                                         function grow() { var a = []; while (true) a.push(new Array(1000).fill(a.length)); }
                                                         function ok(n) { var o = []; for (var i = 0; i < 1000; i++) o.push({ i: i }); return 'ok ' + n + ' ' + JSON.stringify(o.slice(0, 2)); }
                                                         function loop(n) { var i; for (i = 0; i < n; i++) {} return i; }
                                                         """;

    // Leaves another heap behind: freed objects between kept ones and another point of the next garbage collection.
    private static final @NotNull String HEAP_HISTORY_SCRIPT = """
                                                               var junk = [];
                                                               for (var i = 0; i < 20000; i++) junk.push({ s: 'x' + i, n: [i] });
                                                               junk = junk.filter(function (value, index) { return index % 7 === 0; });
                                                               junk.length
                                                               """;

    private static final @NotNull String OK_RESULT = "ok 2 [{\"i\":0},{\"i\":1}]";

    private static @NotNull ScriptMachine createMachine(boolean recoveryPointPerCall) throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();
        ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setRecoveryPointPerCall(recoveryPointPerCall)
                                                                                             .build());

        try {
            machine.evaluate("budget.js", BUDGET_SCRIPT);
        } catch (ScriptException | RuntimeException exception) {
            machine.close();

            throw exception;
        }

        return machine;
    }

    @Test
    void step_limit_ends_a_call_at_the_same_step_on_machines_with_different_heaps() throws IOException, ScriptException {
        long[] okSteps = new long[2];
        long[] okFuels = new long[2];
        long[] steps = new long[2];

        for (int index = 0; index < 2; index++) {
            try (ScriptMachine machine = createMachine(true)) {
                if (index == 1) {
                    machine.evaluate("heap.js", HEAP_HISTORY_SCRIPT);
                }

                machine.call("ok", 2);

                okSteps[index] = machine.getLastCallUsage().getSteps();
                okFuels[index] = machine.getLastCallUsage().getFuel();

                machine.setBudget(machine.getBudget().withStepLimit(STEP_LIMIT));

                ScriptBudgetException exception = Assertions.assertThrows(ScriptBudgetException.class, () -> machine.call("churn"));

                Assertions.assertEquals(STEP_LIMIT_MESSAGE, exception.getMessage());

                steps[index] = machine.getLastCallUsage().getSteps();
            }
        }

        Assertions.assertEquals(okSteps[0], okSteps[1]);
        Assertions.assertNotEquals(okFuels[0], okFuels[1], "the heaps give the same fuel");
        Assertions.assertTrue(steps[0] >= STEP_LIMIT && steps[0] < STEP_LIMIT + STEP_CHECK_INTERVAL, "steps " + steps[0]);
        Assertions.assertEquals(steps[0], steps[1]);
    }

    @Test
    void steps_count_the_iterations_of_a_loop() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            long[] steps = new long[4];

            for (int index = 0; index < steps.length; index++) {
                machine.call("loop", (index % 3 + 1) * LOOP_STEP);

                steps[index] = machine.getLastCallUsage().getSteps();
            }

            Assertions.assertEquals(steps[0], steps[3]);
            Assertions.assertEquals(steps[1] - steps[0], steps[2] - steps[1]);
            Assertions.assertTrue(steps[1] - steps[0] >= LOOP_STEP, "steps per loop step " + (steps[1] - steps[0]));
        }
    }

    @Test
    void steps_include_nested_calls_and_pending_jobs() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            machine.defineFunction("hostLoop", 1, call -> call.getMachine().call("loop", call.getInt(0)));
            machine.call("loop", 5 * LOOP_STEP);

            long loopSteps = machine.getLastCallUsage().getSteps();

            machine.evaluate("<test>", "hostLoop(5000)");

            Assertions.assertTrue(machine.getLastCallUsage().getSteps() > loopSteps, "nested call steps " + machine.getLastCallUsage().getSteps());

            machine.evaluate("<test>", "Promise.resolve().then(function () { loop(5000); }); 0");

            Assertions.assertTrue(machine.getLastCallUsage().getSteps() > loopSteps, "pending job steps " + machine.getLastCallUsage().getSteps());
        }
    }

    @Test
    void step_limit_is_not_caught_by_the_script_or_through_a_host_function() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            machine.defineFunction("hostSwallow", 0, call -> {
                try {
                    return call.getMachine().call("spin");
                } catch (ScriptBudgetException exception) {
                    return "swallowed";
                }
            });
            machine.setBudget(machine.getBudget().withStepLimit(STEP_LIMIT));

            Assertions.assertThrows(ScriptBudgetException.class, () -> machine.call("spin"));
            Assertions.assertThrows(ScriptBudgetException.class,
                                    () -> machine.evaluate("<test>", "try { hostSwallow(); } catch (x) { 'caught ' + x }"));
            Assertions.assertTrue(machine.isUsable());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void step_limit_is_checked() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            Assertions.assertEquals(ScriptBudget.UNLIMITED_STEPS, machine.getBudget().getStepLimit());
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.setBudget(machine.getBudget().withStepLimit(0)));

            machine.setBudget(machine.getBudget().withStepLimit(STEP_LIMIT));

            Assertions.assertEquals(STEP_LIMIT, machine.getBudget().getStepLimit());
        }
    }

    @Test
    void soft_limit_ends_a_call_at_the_same_point_on_two_machines() throws IOException, ScriptException {
        long[] fuels = new long[2];
        long[] stateHashes = new long[2];
        String[] okResults = new String[2];

        for (int index = 0; index < 2; index++) {
            try (ScriptMachine machine = createMachine(true)) {
                machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

                Assertions.assertThrows(ScriptBudgetException.class, () -> machine.call("churn"));

                fuels[index]       = machine.getLastCallUsage().getFuel();
                stateHashes[index] = ScriptFrameScenario.computeStateHash(machine);
                okResults[index]   = String.valueOf(machine.call("ok", 2));
            }
        }

        Assertions.assertTrue(fuels[0] >= SOFT_FUEL_LIMIT && fuels[0] < HARD_FUEL_LIMIT, "fuel " + fuels[0]);
        Assertions.assertEquals(fuels[0], fuels[1]);
        Assertions.assertEquals(stateHashes[0], stateHashes[1]);
        Assertions.assertEquals(OK_RESULT, okResults[0]);
        Assertions.assertEquals(OK_RESULT, okResults[1]);
    }

    @Test
    void soft_limit_is_not_caught_by_the_script() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

            Assertions.assertThrows(ScriptBudgetException.class, () -> machine.call("spin"));
            Assertions.assertTrue(machine.isUsable());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void soft_limit_is_not_caught_through_a_host_function() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            machine.defineFunction("hostSpin", 0, call -> call.getMachine().call("spin"));
            machine.defineFunction("hostSwallow", 0, call -> {
                try {
                    return call.getMachine().call("spin");
                } catch (ScriptBudgetException exception) {
                    return "swallowed";
                }
            });
            machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

            Assertions.assertThrows(ScriptBudgetException.class, () -> machine.evaluate("<test>", "try { hostSpin(); } catch (x) { 'caught ' + x }"));
            Assertions.assertThrows(ScriptBudgetException.class,
                                    () -> machine.evaluate("<test>", "try { hostSwallow(); } catch (x) { 'caught ' + x }"));
            Assertions.assertTrue(machine.isUsable());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void out_of_memory_is_not_caught_by_the_script_or_through_a_host_function() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setMemoryLimit(SMALL_MEMORY_LIMIT).build())) {
            machine.evaluate("budget.js", BUDGET_SCRIPT);
            machine.defineFunction("hostGrow", 0, call -> call.getMachine().call("grow"));

            ScriptMemoryException direct = Assertions.assertThrows(ScriptMemoryException.class,
                                                                   () -> machine.evaluate("<test>", "try { grow(); } catch (x) { 'caught ' + x }"));
            ScriptMemoryException nested = Assertions.assertThrows(ScriptMemoryException.class,
                                                                   () -> machine.evaluate("<test>", "try { hostGrow(); } catch (x) { 'caught ' + x }"));

            Assertions.assertEquals("InternalError: out of memory", direct.getMessage());
            Assertions.assertEquals("InternalError: out of memory", nested.getMessage());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void nested_trap_that_the_host_swallows_traps_the_call_at_once() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            boolean[] marked = new boolean[1];

            machine.defineFunction("hostFlood", 0, call -> {
                try {
                    return call.getMachine().call("flood");
                } catch (ScriptTrapException exception) {
                    return "swallowed";
                }
            });
            machine.defineFunction("hostMark", 0, call -> {
                marked[0] = true;

                return null;
            });
            machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

            long stateHash = ScriptFrameScenario.computeStateHash(machine);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class,
                                                               () -> machine.evaluate("<test>", "var x = hostFlood(); hostMark();"));

            Assertions.assertFalse(marked[0]);
            Assertions.assertTrue(trap.isOutOfFuel());
            Assertions.assertTrue(trap.isRecovered());
            Assertions.assertEquals(stateHash, ScriptFrameScenario.computeStateHash(machine));
            Assertions.assertEquals("undefined", machine.evaluate("<test>", "typeof x"));
        }
    }

    @Test
    void hard_limit_traps_and_returns_to_the_state_before_the_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true);
             ScriptMachine clean = createMachine(true)) {
            machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

            long stateHash = ScriptFrameScenario.computeStateHash(machine);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call("flood"));

            Assertions.assertTrue(trap.isOutOfFuel());
            Assertions.assertTrue(trap.isRecovered());
            Assertions.assertEquals(HARD_FUEL_LIMIT, machine.getLastCallUsage().getFuel());
            Assertions.assertEquals(stateHash, ScriptFrameScenario.computeStateHash(machine));
            Assertions.assertEquals(clean.call("ok", 2), machine.call("ok", 2));
            Assertions.assertEquals(ScriptFrameScenario.computeStateHash(clean), ScriptFrameScenario.computeStateHash(machine));
        }
    }

    @Test
    void trap_returns_to_the_marked_recovery_point() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(false)) {
            machine.markRecoveryPoint();

            long stateHash = ScriptFrameScenario.computeStateHash(machine);

            machine.call("ok", 1);
            machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call("flood"));

            Assertions.assertTrue(trap.isRecovered());
            Assertions.assertEquals(stateHash, ScriptFrameScenario.computeStateHash(machine));
        }
    }

    @Test
    void trap_without_a_recovery_point_waits_for_a_restored_snapshot() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(false)) {
            ScriptSnapshot clean = ScriptFrameScenario.captureSnapshot(machine);

            machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call("flood"));

            Assertions.assertTrue(trap.isOutOfFuel());
            Assertions.assertFalse(trap.isRecovered());
            Assertions.assertFalse(machine.isUsable());
            Assertions.assertThrows(IllegalStateException.class, () -> machine.call("ok", 2));
            Assertions.assertThrows(IllegalStateException.class, () -> ScriptFrameScenario.captureSnapshot(machine));

            clean.restore(machine);

            Assertions.assertTrue(machine.isUsable());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void fuel_limits_are_checked() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.setBudget(machine.getBudget().withFuelLimits(0, HARD_FUEL_LIMIT)));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.setBudget(machine.getBudget().withFuelLimits(HARD_FUEL_LIMIT, SOFT_FUEL_LIMIT)));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.setBudget(machine.getBudget().withFuelLimits(ScriptBudget.UNLIMITED_FUEL, 0)));

            machine.setBudget(machine.getBudget().withFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT));

            Assertions.assertEquals(SOFT_FUEL_LIMIT, machine.getBudget().getSoftFuelLimit());
            Assertions.assertEquals(HARD_FUEL_LIMIT, machine.getBudget().getHardFuelLimit());
        }
    }

    @Test
    void hard_limit_without_a_soft_limit_traps_a_call_that_the_step_limit_does_not_end() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            machine.setBudget(machine.getBudget().withStepLimit(STEP_LIMIT));
            machine.setBudget(machine.getBudget().withFuelLimits(ScriptBudget.UNLIMITED_FUEL, HARD_FUEL_LIMIT));

            Assertions.assertEquals(ScriptBudget.UNLIMITED_FUEL, machine.getBudget().getSoftFuelLimit());
            Assertions.assertEquals(HARD_FUEL_LIMIT, machine.getBudget().getHardFuelLimit());

            ScriptBudgetException budget = Assertions.assertThrows(ScriptBudgetException.class, () -> machine.call("spin"));
            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call("flood"));

            Assertions.assertEquals(STEP_LIMIT_MESSAGE, budget.getMessage());
            Assertions.assertTrue(trap.isOutOfFuel());
            Assertions.assertTrue(trap.isRecovered());
            Assertions.assertEquals(HARD_FUEL_LIMIT, machine.getLastCallUsage().getFuel());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }
}

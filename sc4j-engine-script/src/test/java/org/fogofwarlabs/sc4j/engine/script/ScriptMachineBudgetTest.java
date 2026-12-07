package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the fuel budget of a script machine: the soft limit ends a call cleanly at the same point on every machine, even a call that catches
 * every error or meets the limit in a nested call of a host function, as running out of memory does; the hard limit traps a call that runs
 * long without a check of the soft limit and returns the machine to its recovery point, after which it runs as a clean machine; without a
 * recovery point the machine waits for a restored snapshot.
 */
final class ScriptMachineBudgetTest {
    private static final long SEED = 0x5C4A_2026_1206_00B6L;

    private static final long SOFT_FUEL_LIMIT = 100_000_000L;
    private static final long HARD_FUEL_LIMIT = 1_000_000_000L;
    private static final int SMALL_MEMORY_LIMIT = 4 * 1024 * 1024;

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
    void soft_limit_ends_a_call_at_the_same_point_on_two_machines() throws IOException, ScriptException {
        long[] fuels = new long[2];
        long[] stateHashes = new long[2];
        String[] okResults = new String[2];

        for (int index = 0; index < 2; index++) {
            try (ScriptMachine machine = createMachine(true)) {
                machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

                Assertions.assertThrows(ScriptBudgetException.class, () -> machine.call("churn"));

                fuels[index]       = machine.getLastCallFuel();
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
            machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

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
            machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

            Assertions.assertThrows(ScriptBudgetException.class, () -> machine.evaluate("<test>", "try { hostSpin(); } catch (x) { 'caught ' + x }"));
            Assertions.assertThrows(ScriptBudgetException.class,
                                    () -> machine.evaluate("<test>", "try { hostSwallow(); } catch (x) { 'caught ' + x }"));
            Assertions.assertTrue(machine.isUsable());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void out_of_memory_is_not_caught_through_a_host_function() throws IOException, ScriptException {
        ScriptRuntime runtime = ScriptTestResources.requireScriptRuntime();

        try (ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setMemoryLimit(SMALL_MEMORY_LIMIT).build())) {
            machine.evaluate("budget.js", BUDGET_SCRIPT);
            machine.defineFunction("hostGrow", 0, call -> call.getMachine().call("grow"));

            ScriptException exception = Assertions.assertThrows(ScriptException.class,
                                                                () -> machine.evaluate("<test>", "try { hostGrow(); } catch (x) { 'caught ' + x }"));

            Assertions.assertEquals("InternalError: out of memory", exception.getMessage());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void nested_trap_that_the_host_swallows_still_traps_the_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            machine.defineFunction("hostFlood", 0, call -> {
                try {
                    return call.getMachine().call("flood");
                } catch (ScriptTrapException exception) {
                    return "swallowed";
                }
            });
            machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

            long stateHash = ScriptFrameScenario.computeStateHash(machine);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.evaluate("<test>", "var x = hostFlood()"));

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
            machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

            long stateHash = ScriptFrameScenario.computeStateHash(machine);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call("flood"));

            Assertions.assertTrue(trap.isOutOfFuel());
            Assertions.assertTrue(trap.isRecovered());
            Assertions.assertEquals(HARD_FUEL_LIMIT, machine.getLastCallFuel());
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
            machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call("flood"));

            Assertions.assertTrue(trap.isRecovered());
            Assertions.assertEquals(stateHash, ScriptFrameScenario.computeStateHash(machine));
        }
    }

    @Test
    void trap_without_a_recovery_point_waits_for_a_restored_snapshot() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(false)) {
            ScriptSnapshot clean = machine.captureSnapshot();

            machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

            ScriptTrapException trap = Assertions.assertThrows(ScriptTrapException.class, () -> machine.call("flood"));

            Assertions.assertTrue(trap.isOutOfFuel());
            Assertions.assertFalse(trap.isRecovered());
            Assertions.assertFalse(machine.isUsable());
            Assertions.assertThrows(IllegalStateException.class, () -> machine.call("ok", 2));
            Assertions.assertThrows(IllegalStateException.class, machine::captureSnapshot);

            machine.restoreSnapshot(clean);

            Assertions.assertTrue(machine.isUsable());
            Assertions.assertEquals(OK_RESULT, machine.call("ok", 2));
        }
    }

    @Test
    void fuel_limits_are_checked() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(true)) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.setFuelLimits(0, HARD_FUEL_LIMIT));
            Assertions.assertThrows(IllegalArgumentException.class, () -> machine.setFuelLimits(HARD_FUEL_LIMIT, SOFT_FUEL_LIMIT));

            machine.setFuelLimits(SOFT_FUEL_LIMIT, HARD_FUEL_LIMIT);

            Assertions.assertEquals(SOFT_FUEL_LIMIT, machine.getSoftFuelLimit());
            Assertions.assertEquals(HARD_FUEL_LIMIT, machine.getHardFuelLimit());
        }
    }
}

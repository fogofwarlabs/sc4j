package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the usage of a call: the steps and the fuel of the last call and of the running call so far with the limits of the call, read without
 * a change of the steps, the fuel or the state hash of the call.
 */
@RequiresWasmtime
final class ScriptCallUsageTest {
    private static final long SEED = 0x5C4A_2026_1207_0009L;

    private static final long STEP_LIMIT = 1_000_000L;
    private static final long HARD_FUEL_LIMIT = 1_000_000_000L;
    private static final int LOOP_STEP = 1000;

    private static final @NotNull String USAGE_SCRIPT = """
                                                        function loop(n) { var i; for (i = 0; i < n; i++) {} return i; }
                                                        function measured(n) { probe(); var o = []; for (var i = 0; i < n; i++) o.push({ i: i }); loop(n); probe(); return o.length; }
                                                        function bracketed(n) { probe(); loop(n); probe(); }
                                                        """;

    private static @NotNull ScriptMachine createMachine(@NotNull List<@NotNull ScriptCallUsage> usages, boolean probed) throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();
        ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());

        try {
            machine.defineFunction("probe", 0, call -> {
                if (probed) {
                    usages.add(call.getMachine().getRunningCallUsage());
                }

                return null;
            });

            machine.evaluate("usage.js", USAGE_SCRIPT);

            machine.setBudget(machine.getBudget().withStepLimit(STEP_LIMIT));
            machine.setBudget(machine.getBudget().withFuelLimits(ScriptBudget.UNLIMITED_FUEL, HARD_FUEL_LIMIT));
        } catch (ScriptException | RuntimeException exception) {
            machine.close();

            throw exception;
        }

        return machine;
    }


    @Test
    void last_call_usage_gives_the_steps_and_the_fuel_of_the_call_with_its_limits() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(new ArrayList<>(), false)) {
            machine.call("loop", LOOP_STEP);

            ScriptCallUsage usage = machine.getLastCallUsage();

            Assertions.assertEquals(machine.getLastCallUsage().getSteps(), usage.getSteps());
            Assertions.assertEquals(machine.getLastCallUsage().getFuel(), usage.getFuel());
            Assertions.assertEquals(STEP_LIMIT, usage.getBudget().getStepLimit());
            Assertions.assertEquals(HARD_FUEL_LIMIT, usage.getBudget().getHardFuelLimit());
            Assertions.assertTrue(usage.getSteps() >= LOOP_STEP, "steps " + usage.getSteps());
            Assertions.assertEquals((double) usage.getSteps() / STEP_LIMIT, usage.computeStepShare());
            Assertions.assertEquals((double) usage.getFuel() / HARD_FUEL_LIMIT, usage.computeFuelShare());
        }
    }

    @Test
    void reading_the_running_call_usage_leaves_the_steps_the_fuel_and_the_state_hash_as_they_are() throws IOException, ScriptException {
        List<ScriptCallUsage> usages = new ArrayList<>();
        long[] steps = new long[2];
        long[] fuels = new long[2];
        long[] stateHashes = new long[2];

        for (int index = 0; index < 2; index++) {
            try (ScriptMachine machine = createMachine(usages, index == 1)) {
                Assertions.assertEquals(LOOP_STEP, machine.call("measured", LOOP_STEP));

                steps[index]       = machine.getLastCallUsage().getSteps();
                fuels[index]       = machine.getLastCallUsage().getFuel();
                stateHashes[index] = ScriptFrameScenario.computeStateHash(machine);
            }
        }

        Assertions.assertEquals(steps[0], steps[1]);
        Assertions.assertEquals(fuels[0], fuels[1]);
        Assertions.assertEquals(stateHashes[0], stateHashes[1]);
        Assertions.assertEquals(2, usages.size());

        ScriptCallUsage between = usages.get(1).subtract(usages.get(0));

        Assertions.assertTrue(between.getSteps() >= LOOP_STEP && between.getSteps() < steps[1], "steps " + between.getSteps());
        Assertions.assertTrue(between.getFuel() > 0 && between.getFuel() < fuels[1], "fuel " + between.getFuel());
        Assertions.assertEquals(STEP_LIMIT, between.getBudget().getStepLimit());
        Assertions.assertEquals(HARD_FUEL_LIMIT, between.getBudget().getHardFuelLimit());
    }

    @Test
    void running_call_usage_counts_the_steps_of_the_code_between_two_readings() throws IOException, ScriptException {
        List<ScriptCallUsage> usages = new ArrayList<>();
        long[] loopSteps = new long[2];

        try (ScriptMachine machine = createMachine(usages, true)) {
            for (int index = 0; index < 2; index++) {
                machine.call("loop", (index + 1) * LOOP_STEP);

                loopSteps[index] = machine.getLastCallUsage().getSteps();
            }

            machine.call("bracketed", LOOP_STEP);
            machine.call("bracketed", 2 * LOOP_STEP);
        }

        long shorter = usages.get(1).subtract(usages.get(0)).getSteps();
        long longer = usages.get(3).subtract(usages.get(2)).getSteps();

        Assertions.assertEquals(loopSteps[1] - loopSteps[0], longer - shorter);
    }

    @Test
    void running_call_usage_is_refused_outside_a_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine(new ArrayList<>(), false)) {
            Assertions.assertThrows(IllegalStateException.class, machine::getRunningCallUsage);
        }
    }
}

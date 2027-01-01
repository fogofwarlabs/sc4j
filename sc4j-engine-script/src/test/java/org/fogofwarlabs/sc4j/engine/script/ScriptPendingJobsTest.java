package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the pending jobs that the owner runs: a host function runs the jobs that the calling script queued, and a job that the budget ends
 * leaves the later jobs pending for a run between calls.
 */
@RequiresWasmtime
final class ScriptPendingJobsTest {
    private static final long SEED = 0x5C4A_2026_1206_00BAL;

    private static final long STEP_LIMIT = 1_000_000L;

    private static final @NotNull String SPINNING_JOBS_SCRIPT = """
                                                                var x = 0;
                                                                Promise.resolve().then(function () { for (;;) {} });
                                                                Promise.resolve().then(function () { for (;;) {} });
                                                                Promise.resolve().then(function () { x = 2; });
                                                                x = 1;
                                                                """;

    private static @NotNull ScriptMachine createMachine() throws IOException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        return runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }


    @Test
    void host_function_runs_the_pending_jobs_of_the_calling_script() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.defineFunction("hostRunJobs", 0, call -> {
                call.getMachine().runPendingJobs();

                return null;
            });

            Assertions.assertEquals(1, machine.evaluate("<test>", "var x = 0; Promise.resolve().then(() => { x = 1; }); hostRunJobs(); x"));
        }
    }

    @Test
    void job_ended_by_the_budget_leaves_the_later_jobs_pending() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.setBudget(machine.getBudget().withStepLimit(STEP_LIMIT));

            Assertions.assertThrows(ScriptBudgetException.class, () -> machine.evaluate("jobs.js", SPINNING_JOBS_SCRIPT));
            Assertions.assertThrows(ScriptBudgetException.class, machine::runPendingJobs);
            Assertions.assertTrue(machine.getLastCallUsage().getSteps() >= STEP_LIMIT, "steps " + machine.getLastCallUsage().getSteps());

            machine.setBudget(machine.getBudget().withStepLimit(ScriptBudget.UNLIMITED_STEPS));
            machine.runPendingJobs();

            Assertions.assertEquals(2, machine.evaluate("<test>", "x"));
        }
    }

    @Test
    void run_without_pending_jobs_takes_no_steps() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            machine.evaluate("<test>", "var x = 0; for (var i = 0; i < 1000; i++) { x += i; }");
            machine.runPendingJobs();

            Assertions.assertEquals(0, machine.getLastCallUsage().getSteps());
            Assertions.assertEquals(499500, machine.evaluate("<test>", "x"));
        }
    }
}

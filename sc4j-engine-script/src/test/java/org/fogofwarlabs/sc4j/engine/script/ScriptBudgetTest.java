package org.fogofwarlabs.sc4j.engine.script;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the limits of a budget that is created from a step limit.
 */
final class ScriptBudgetTest {
    private static final long HARD_FUEL_PER_STEP = 40_000L;

    @Test
    void of_steps_should_limit_the_hard_fuel_in_proportion() {
        ScriptBudget budget = ScriptBudget.ofSteps(1_000);

        Assertions.assertEquals(1_000, budget.getStepLimit());
        Assertions.assertEquals(ScriptBudget.UNLIMITED_FUEL, budget.getSoftFuelLimit());
        Assertions.assertEquals(1_000 * HARD_FUEL_PER_STEP, budget.getHardFuelLimit());
    }

    @Test
    void of_steps_should_not_limit_the_fuel_when_the_product_overflows() {
        long largest = Long.MAX_VALUE / HARD_FUEL_PER_STEP;

        Assertions.assertEquals(largest * HARD_FUEL_PER_STEP, ScriptBudget.ofSteps(largest).getHardFuelLimit());
        Assertions.assertEquals(ScriptBudget.UNLIMITED_FUEL, ScriptBudget.ofSteps(largest + 1).getHardFuelLimit());
        Assertions.assertEquals(ScriptBudget.UNLIMITED_FUEL, ScriptBudget.ofSteps(ScriptBudget.UNLIMITED_STEPS).getHardFuelLimit());
    }

    @Test
    void of_steps_should_reject_a_limit_that_is_not_positive() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ScriptBudget.ofSteps(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ScriptBudget.ofSteps(-1));
    }
}

package org.fogofwarlabs.sc4j.engine.pool;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the pool capacity keys and pool capacities: range checks, the order of set values and combining pool capacities.
 */
final class PoolCapacitiesTest {
    private static final @NotNull PoolCapacityKey ORDERS = new PoolCapacityKey("orders", 100);
    private static final @NotNull PoolCapacityKey PATHS = new PoolCapacityKey("paths");

    @Test
    void set_should_accept_values_from_zero_up_to_the_maximum() {
        PoolCapacities capacities = new PoolCapacities.Builder().set(ORDERS, 100).set(PATHS, Integer.MAX_VALUE).build();
        PoolCapacityKey units = Unit.KIND.getPoolCapacityKey();

        Assertions.assertEquals(100, capacities.get(ORDERS));
        Assertions.assertEquals(Integer.MAX_VALUE, capacities.get(PATHS));
        Assertions.assertEquals(0, new PoolCapacities.Builder().set(ORDERS, 0).build().get(ORDERS));
        Assertions.assertEquals(EntityPool.MAXIMUM_CAPACITY, units.getMaximum());
        Assertions.assertEquals(EntityPool.MAXIMUM_CAPACITY, new PoolCapacities.Builder().set(units, EntityPool.MAXIMUM_CAPACITY).build().get(units));
    }

    @Test
    void set_should_reject_a_negative_value_and_a_value_above_the_maximum() {
        PoolCapacityKey units = Unit.KIND.getPoolCapacityKey();

        Assertions.assertThrows(IllegalArgumentException.class, () -> new PoolCapacities.Builder().set(ORDERS, 101));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PoolCapacities.Builder().set(ORDERS, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PoolCapacities.Builder().set(PATHS, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PoolCapacities.Builder().set(units, EntityPool.MAXIMUM_CAPACITY + 1));
    }

    @Test
    void pool_capacity_key_should_reject_an_invalid_name_and_a_negative_maximum() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PoolCapacityKey("queued orders"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PoolCapacityKey(""));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PoolCapacityKey("orders", -1));
        Assertions.assertEquals("unit.queue-2", new PoolCapacityKey("unit.queue-2").getName());
    }

    @Test
    void build_should_keep_the_order_a_key_was_first_set_in() {
        PoolCapacities capacities = new PoolCapacities.Builder().set(PATHS, 3).set(ORDERS, 5).set(PATHS, 7).build();

        Assertions.assertEquals(2, capacities.getCount());
        Assertions.assertSame(PATHS, capacities.getKey(0));
        Assertions.assertEquals(7, capacities.getValue(0));
        Assertions.assertSame(ORDERS, capacities.getKey(1));
        Assertions.assertEquals(5, capacities.getValue(1));
        Assertions.assertNotEquals(new PoolCapacities.Builder().set(ORDERS, 5).set(PATHS, 7).build(), capacities);
        Assertions.assertEquals(new PoolCapacities.Builder().set(PATHS, 7).set(ORDERS, 5).build(), capacities);
    }

    @Test
    void get_should_return_zero_for_a_pool_capacity_that_is_not_set() {
        PoolCapacities capacities = new PoolCapacities.Builder().set(ORDERS, 5).build();

        Assertions.assertEquals(0, capacities.get(PATHS));
        Assertions.assertFalse(capacities.contains(PATHS));
        Assertions.assertTrue(capacities.contains(ORDERS));
        Assertions.assertEquals(0, PoolCapacities.EMPTY.getCount());
        Assertions.assertEquals(0, PoolCapacities.EMPTY.get(ORDERS));
    }

    @Test
    void with_should_replace_the_values_of_the_overrides_and_keep_the_others() {
        PoolCapacities base = new PoolCapacities.Builder().set(ORDERS, 5).set(PATHS, 7).build();
        PoolCapacities overrides = new PoolCapacities.Builder().set(PATHS, 9).build();
        PoolCapacities combined = base.with(overrides);

        Assertions.assertEquals(5, combined.get(ORDERS));
        Assertions.assertEquals(9, combined.get(PATHS));
        Assertions.assertSame(ORDERS, combined.getKey(0));
        Assertions.assertSame(base, base.with(PoolCapacities.EMPTY));
        Assertions.assertEquals(7, base.get(PATHS), "with leaves the base unchanged");
    }
}

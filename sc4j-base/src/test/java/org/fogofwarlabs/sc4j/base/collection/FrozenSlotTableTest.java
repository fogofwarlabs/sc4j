package org.fogofwarlabs.sc4j.base.collection;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the frozen slot table: one entry per slot, replacement before the freeze, lookups of any slot and the freeze.
 */
final class FrozenSlotTableTest {
    private static final int SLOT_COUNT = 4;

    @Test
    void find_should_return_the_set_entry_and_null_outside_the_table() {
        FrozenSlotTable<String> table = new FrozenSlotTable<>(SLOT_COUNT);

        table.set(1, "first");
        table.set(1, "replaced");
        table.set(SLOT_COUNT - 1, "last");

        Assertions.assertEquals(SLOT_COUNT, table.getSlotCount());
        Assertions.assertEquals("replaced", table.find(1));
        Assertions.assertEquals("last", table.find(SLOT_COUNT - 1));
        Assertions.assertNull(table.find(0));
        Assertions.assertNull(table.find(-1));
        Assertions.assertNull(table.find(SLOT_COUNT));
    }

    @Test
    void set_should_reject_slots_outside_the_table_and_a_frozen_table() {
        FrozenSlotTable<String> table = new FrozenSlotTable<>(SLOT_COUNT);

        Assertions.assertThrows(IllegalArgumentException.class, () -> table.set(SLOT_COUNT, "outside"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> table.set(-1, "outside"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FrozenSlotTable<String>(-1));

        table.set(0, "kept");
        table.freeze();
        table.freeze();

        Assertions.assertTrue(table.isFrozen());
        Assertions.assertThrows(IllegalStateException.class, () -> table.set(0, "late"));
        Assertions.assertEquals("kept", table.find(0));
    }
}

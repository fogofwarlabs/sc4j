package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the column table: typed lookup, registration order, defaults, duplicate keys, machine and local columns.
 */
final class ColumnTableTest {
    private static final @NotNull ColumnKey<IntColumn> COUNT = ColumnKey.ofInt("count", 4, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<ByteColumn> FLAGS = ColumnKey.ofByte("flags", (byte) 0x11, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<BooleanColumn> MARKED = ColumnKey.ofBoolean("marked", true, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> LOCAL_COUNT = ColumnKey.ofInt("localCount", 4, ColumnReset.ON_ALLOCATE)
                                                                              .withScope(StateScope.LOCAL);
    private static final @NotNull ColumnKey<IntColumn> MACHINE_COUNT = ColumnKey.ofInt("machineCount", 4, ColumnReset.ON_ALLOCATE)
                                                                                .withScope(StateScope.MACHINE);

    private static long computeSlotHash(@NotNull ColumnTable table, int index, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        table.contributeStateHash(hash, index, scope);

        return hash.getValue();
    }

    @Test
    void get_should_return_the_typed_column_with_defaults() {
        ColumnTable table = new ColumnTable(List.of(COUNT, FLAGS, MARKED), 3);

        Assertions.assertEquals(3, table.getCount());
        Assertions.assertSame(FLAGS, table.getKey(1));
        Assertions.assertEquals(3, table.get(COUNT).getLength());
        Assertions.assertEquals(4, table.get(COUNT).get(2));
        Assertions.assertEquals((byte) 0x11, table.get(FLAGS).get(2));
        Assertions.assertTrue(table.get(MARKED).get(2));
        Assertions.assertTrue(table.contains(MARKED));
    }

    @Test
    void reset_slot_should_reset_only_the_reset_columns() {
        ColumnTable table = new ColumnTable(List.of(COUNT, FLAGS, MARKED), 3);

        table.get(COUNT).set(1, 9);
        table.get(FLAGS).set(1, (byte) 2);
        table.get(MARKED).set(1, false);

        table.resetSlot(1);

        Assertions.assertEquals(4, table.get(COUNT).get(1));
        Assertions.assertEquals((byte) 2, table.get(FLAGS).get(1));
        Assertions.assertTrue(table.get(MARKED).get(1));
    }

    @Test
    void get_write_count_should_count_every_set_and_reset_of_every_column() {
        ColumnTable table = new ColumnTable(List.of(COUNT, FLAGS, MARKED), 3);

        Assertions.assertEquals(0L, table.getWriteCount());

        table.get(COUNT).set(1, 4);
        table.get(FLAGS).set(0, (byte) 1);
        table.get(MARKED).set(2, false);
        table.get(COUNT).reset(1);

        Assertions.assertEquals(2L, table.get(COUNT).getWriteCount());
        Assertions.assertEquals(1L, table.get(MARKED).getWriteCount());
        Assertions.assertEquals(4L, table.getWriteCount());

        table.resetSlot(0);

        Assertions.assertEquals(6L, table.getWriteCount());
    }

    @Test
    void local_columns_stay_out_of_the_hash_and_follow_the_slots() {
        ColumnTable table = new ColumnTable(List.of(COUNT, LOCAL_COUNT), 3);
        ColumnTable shared = new ColumnTable(List.of(COUNT), 3);

        table.get(LOCAL_COUNT).set(1, 9);

        Assertions.assertEquals(computeSlotHash(shared, 1, StateScope.SHARED), computeSlotHash(table, 1, StateScope.SHARED));
        Assertions.assertEquals(computeSlotHash(shared, 1, StateScope.MACHINE), computeSlotHash(table, 1, StateScope.MACHINE),
                                "the full hash leaves the local column out");

        table.resetSlot(1);
        table.resize(5);

        Assertions.assertEquals(4, table.get(LOCAL_COUNT).get(1), "an allocation resets a local column as any other");
        Assertions.assertEquals(5, table.get(LOCAL_COUNT).getLength());
    }

    @Test
    void machine_columns_stay_out_of_the_shared_hash_only() {
        ColumnTable table = new ColumnTable(List.of(COUNT, MACHINE_COUNT), 3);
        ColumnTable shared = new ColumnTable(List.of(COUNT), 3);
        long fullHash = computeSlotHash(table, 1, StateScope.MACHINE);

        table.get(MACHINE_COUNT).set(1, 9);

        Assertions.assertEquals(computeSlotHash(shared, 1, StateScope.SHARED), computeSlotHash(table, 1, StateScope.SHARED),
                                "the shared hash leaves the machine column out");
        Assertions.assertNotEquals(fullHash, computeSlotHash(table, 1, StateScope.MACHINE), "the full hash holds the machine column");
    }

    @Test
    void constructor_should_reject_a_key_listed_twice_and_get_an_unknown_key() {
        ColumnTable table = new ColumnTable(List.of(COUNT), 2);

        Assertions.assertThrows(IllegalArgumentException.class, () -> new ColumnTable(List.of(COUNT, COUNT), 2));
        Assertions.assertThrows(IllegalArgumentException.class, () -> table.get(FLAGS));
        Assertions.assertFalse(table.contains(FLAGS));
    }
}

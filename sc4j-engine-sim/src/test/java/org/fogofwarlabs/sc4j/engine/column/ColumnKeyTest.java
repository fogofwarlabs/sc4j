package org.fogofwarlabs.sc4j.engine.column;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the column keys: every key has one local key, which describes the same column under an identity of its own.
 */
final class ColumnKeyTest {
    private static final int DEFAULT_MARK = 5;
    private static final int LENGTH = 3;

    private static final @NotNull ColumnKey<IntColumn> MARK = ColumnKey.ofInt("mark", DEFAULT_MARK, ColumnReset.ON_ALLOCATE);

    @Test
    void to_local_should_return_the_one_local_key_of_the_same_column() {
        ColumnKey<IntColumn> local = MARK.toLocal();
        IntColumn column = local.createColumn(LENGTH);

        Assertions.assertFalse(MARK.isLocal(), "a key is shared unless it is local");
        Assertions.assertTrue(local.isLocal());
        Assertions.assertNotSame(MARK, local);
        Assertions.assertSame(local, MARK.toLocal(), "every call returns the same local key");
        Assertions.assertSame(local, local.toLocal(), "a local key is its own local key");
        Assertions.assertEquals(MARK.getName(), local.getName());
        Assertions.assertSame(MARK.getColumnType(), local.getColumnType());
        Assertions.assertSame(MARK.getReset(), local.getReset());
        Assertions.assertSame(local, column.getKey());
        Assertions.assertEquals(LENGTH, column.getLength());
        Assertions.assertEquals(DEFAULT_MARK, column.get(LENGTH - 1));
    }
}

package org.fogofwarlabs.sc4j.engine.column;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the column keys: every key has one key of each scope, which describe the same column under identities of their own.
 */
final class ColumnKeyTest {
    private static final int DEFAULT_MARK = 5;
    private static final int LENGTH = 3;

    private static final @NotNull ColumnKey<IntColumn> MARK = ColumnKey.ofInt("mark", DEFAULT_MARK, ColumnReset.ON_ALLOCATE);

    @Test
    void with_local_scope_should_return_the_one_local_key_of_the_same_column() {
        ColumnKey<IntColumn> local = MARK.withScope(ColumnScope.LOCAL);
        IntColumn column = local.createColumn(LENGTH);

        Assertions.assertSame(ColumnScope.SHARED, MARK.getScope(), "a key is shared unless another scope is taken");
        Assertions.assertFalse(MARK.isLocal());
        Assertions.assertSame(ColumnScope.LOCAL, local.getScope());
        Assertions.assertTrue(local.isLocal());
        Assertions.assertNotSame(MARK, local);
        Assertions.assertSame(local, MARK.withScope(ColumnScope.LOCAL), "every call returns the same local key");
        Assertions.assertSame(local, local.withScope(ColumnScope.LOCAL), "a local key is its own local key");
        Assertions.assertSame(MARK, local.withScope(ColumnScope.SHARED), "every key of the column leads back to the shared key");
        Assertions.assertEquals(MARK.getName(), local.getName());
        Assertions.assertSame(MARK.getColumnType(), local.getColumnType());
        Assertions.assertSame(MARK.getReset(), local.getReset());
        Assertions.assertSame(local, column.getKey());
        Assertions.assertEquals(LENGTH, column.getLength());
        Assertions.assertEquals(DEFAULT_MARK, column.get(LENGTH - 1));
    }

    @Test
    void with_restored_local_scope_should_return_the_one_restored_local_key_of_the_same_column() {
        ColumnKey<IntColumn> restored = MARK.withScope(ColumnScope.RESTORED_LOCAL);
        ColumnKey<IntColumn> local = MARK.withScope(ColumnScope.LOCAL);
        IntColumn column = restored.createColumn(LENGTH);

        Assertions.assertSame(ColumnScope.RESTORED_LOCAL, restored.getScope());
        Assertions.assertTrue(restored.isLocal(), "a restored local column stays out of the state hash");
        Assertions.assertTrue(restored.isRestored());
        Assertions.assertFalse(MARK.isRestored());
        Assertions.assertFalse(local.isRestored(), "a local column stays out of the snapshot");
        Assertions.assertNotSame(MARK, restored);
        Assertions.assertNotSame(local, restored);
        Assertions.assertSame(restored, MARK.withScope(ColumnScope.RESTORED_LOCAL), "every call returns the same restored local key");
        Assertions.assertSame(restored, local.withScope(ColumnScope.RESTORED_LOCAL));
        Assertions.assertSame(restored, restored.withScope(ColumnScope.RESTORED_LOCAL), "a restored local key is its own restored local key");
        Assertions.assertSame(local, restored.withScope(ColumnScope.LOCAL));
        Assertions.assertSame(MARK, restored.withScope(ColumnScope.SHARED));
        Assertions.assertEquals(MARK.getName(), restored.getName());
        Assertions.assertSame(MARK.getColumnType(), restored.getColumnType());
        Assertions.assertSame(restored, column.getKey());
        Assertions.assertEquals(DEFAULT_MARK, column.get(LENGTH - 1));
    }
}

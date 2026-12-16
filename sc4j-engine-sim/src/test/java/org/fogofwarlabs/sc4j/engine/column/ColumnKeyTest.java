package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a column key has one key per scope, each describing the same column.
 */
final class ColumnKeyTest {
    private static final int DEFAULT_MARK = 5;
    private static final int LENGTH = 3;

    private static final @NotNull ColumnKey<IntColumn> MARK = ColumnKey.ofInt("mark", DEFAULT_MARK, ColumnReset.ON_ALLOCATE);

    @Test
    void with_scope_should_return_the_one_local_key_of_the_same_column() {
        ColumnKey<IntColumn> local = MARK.withScope(StateScope.LOCAL);
        IntColumn column = local.createColumn(LENGTH);

        Assertions.assertSame(StateScope.SHARED, MARK.getScope(), "a key is shared unless another scope is taken");
        Assertions.assertSame(StateScope.LOCAL, local.getScope());
        Assertions.assertNotSame(MARK, local);
        Assertions.assertSame(local, MARK.withScope(StateScope.LOCAL), "every call returns the same local key");
        Assertions.assertSame(local, local.withScope(StateScope.LOCAL), "a local key is its own local key");
        Assertions.assertSame(MARK, local.withScope(StateScope.SHARED), "every key of the column leads back to the shared key");
        Assertions.assertEquals(MARK.getName(), local.getName());
        Assertions.assertSame(MARK.getColumnType(), local.getColumnType());
        Assertions.assertSame(MARK.getReset(), local.getReset());
        Assertions.assertSame(local, column.getKey());
        Assertions.assertEquals(LENGTH, column.getLength());
        Assertions.assertEquals(DEFAULT_MARK, column.get(LENGTH - 1));
    }

    @Test
    void with_scope_should_return_the_one_machine_key_of_the_same_column() {
        ColumnKey<IntColumn> machine = MARK.withScope(StateScope.MACHINE);
        ColumnKey<IntColumn> local = MARK.withScope(StateScope.LOCAL);
        IntColumn column = machine.createColumn(LENGTH);

        Assertions.assertSame(StateScope.MACHINE, machine.getScope());
        Assertions.assertNotSame(MARK, machine);
        Assertions.assertNotSame(local, machine);
        Assertions.assertSame(machine, MARK.withScope(StateScope.MACHINE), "every call returns the same machine key");
        Assertions.assertSame(machine, local.withScope(StateScope.MACHINE));
        Assertions.assertSame(machine, machine.withScope(StateScope.MACHINE), "a machine key is its own machine key");
        Assertions.assertSame(local, machine.withScope(StateScope.LOCAL));
        Assertions.assertSame(MARK, machine.withScope(StateScope.SHARED));
        Assertions.assertEquals(MARK.getName(), machine.getName());
        Assertions.assertSame(MARK.getColumnType(), machine.getColumnType());
        Assertions.assertSame(machine, column.getKey());
        Assertions.assertEquals(DEFAULT_MARK, column.get(LENGTH - 1));
    }
}

package org.fogofwarlabs.sc4j.engine.trigger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link ValueOperation} sets, adds and subtracts within the {@code int} range and is found by its map name.
 */
final class ValueOperationTest {
    @Test
    void apply_should_set_add_and_subtract_the_amount() {
        Assertions.assertEquals(3, ValueOperation.SET.apply(10, 3));
        Assertions.assertEquals(13, ValueOperation.ADD.apply(10, 3));
        Assertions.assertEquals(7, ValueOperation.SUBTRACT.apply(10, 3));
    }

    @Test
    void apply_should_stop_at_the_ends_of_the_int_range() {
        Assertions.assertEquals(Integer.MAX_VALUE, ValueOperation.ADD.apply(Integer.MAX_VALUE, 1));
        Assertions.assertEquals(Integer.MIN_VALUE, ValueOperation.ADD.apply(Integer.MIN_VALUE, -1));
        Assertions.assertEquals(Integer.MIN_VALUE, ValueOperation.SUBTRACT.apply(Integer.MIN_VALUE, 1));
        Assertions.assertEquals(Integer.MAX_VALUE, ValueOperation.SUBTRACT.apply(0, Integer.MIN_VALUE));
    }

    @Test
    void find_should_return_the_operation_of_each_map_name() {
        for (ValueOperation operation : ValueOperation.values()) {
            Assertions.assertSame(operation, ValueOperation.find(operation.getMapName()));
        }

        Assertions.assertNull(ValueOperation.find("multiply"));
    }
}

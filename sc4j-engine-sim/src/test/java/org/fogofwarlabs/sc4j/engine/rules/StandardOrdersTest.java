package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link StandardOrders} finds the standard order types a content declares.
 */
final class StandardOrdersTest {
    private static final @NotNull String NAMESPACE = "test";
    private static final @NotNull String MOVE_NAME = "move";

    @Test
    void find_should_return_the_order_types_of_the_namespace_of_the_move_order() {
        ContentRegistry content = new ContentRegistry();
        StandardOrders orders = StandardOrders.create(NAMESPACE);

        orders.register(content);

        StandardOrders found = StandardOrders.find(content);

        Assertions.assertNotNull(found);
        Assertions.assertEquals(orders.getTypes(), found.getTypes());
    }

    @Test
    void find_should_return_null_when_the_content_lacks_a_standard_order_type() {
        ContentRegistry content = new ContentRegistry();

        Assertions.assertNull(StandardOrders.find(content));

        content.register(new OrderType(ContentId.of(NAMESPACE, MOVE_NAME)));

        Assertions.assertNull(StandardOrders.find(content));
    }
}

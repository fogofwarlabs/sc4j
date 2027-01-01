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
    void find_should_return_null_when_the_content_lacks_the_move_order_type() {
        ContentRegistry content = new ContentRegistry();

        Assertions.assertNull(StandardOrders.find(content));

        content.register(new OrderType(ContentId.of(NAMESPACE, StandardOrder.STOP.getName())));

        Assertions.assertNull(StandardOrders.find(content));
    }

    @Test
    void an_order_the_content_does_not_declare_should_have_no_type() {
        ContentRegistry content = new ContentRegistry();
        OrderType move = new OrderType(ContentId.of(NAMESPACE, StandardOrder.MOVE.getName()));

        content.register(move);

        StandardOrders found = StandardOrders.find(content);

        Assertions.assertNotNull(found);
        Assertions.assertSame(move, found.getType(StandardOrder.MOVE));
        Assertions.assertSame(move, found.findType(StandardOrder.MOVE));
        Assertions.assertNull(found.findType(StandardOrder.PATROL));
        Assertions.assertThrows(IllegalStateException.class, () -> found.getType(StandardOrder.PATROL));
    }
}

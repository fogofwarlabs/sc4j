package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that an {@link OrderRegistry} holds one behavior per order type of its list and that a unit type keeps an idle order per controller kind.
 */
final class OrderRegistryTest {
    private static final int PLAYER_COUNT = 1;

    private static final @NotNull OrderBehavior<OrderContext> WALK = (context, unit) -> {
        unit.setPosition(unit.getPositionX() + 1, unit.getPositionY());
    };
    private static final @NotNull OrderBehavior<OrderContext> HOLD = (context, unit) -> {
    };

    private static @NotNull TypeRegistry<OrderType> registryOf(@NotNull OrderType @NotNull ... types) {
        TypeRegistry<OrderType> registry = new TypeRegistry<>("order type");

        for (OrderType type : types) {
            registry.register(type);
        }

        registry.freeze();

        return registry;
    }

    private final @NotNull OrderType move;
    private final @NotNull OrderType stop;
    private final @NotNull OrderType patrol;

    OrderRegistryTest() {
        this.move   = new OrderType(ContentId.of("test", "move"));
        this.stop   = new OrderType(ContentId.of("test", "stop"));
        this.patrol = new OrderType(ContentId.of("test", "patrol"));
    }

    @Test
    void register_should_fill_the_slot_of_each_type_and_share_instances() {
        OrderRegistry<OrderBehavior<OrderContext>> registry = new OrderRegistry<>(registryOf(this.move, this.stop, this.patrol));

        registry.register(this.move, WALK);
        registry.register(this.patrol, WALK);
        registry.register(this.stop, HOLD);
        registry.freeze();

        Assertions.assertEquals(3, registry.getCapacity());
        Assertions.assertSame(WALK, registry.get(this.move));
        Assertions.assertSame(WALK, registry.find(2));
        Assertions.assertSame(HOLD, registry.find(this.stop));
        Assertions.assertNull(registry.find(3));
        Assertions.assertNull(registry.find(-1));
        Assertions.assertThrows(IllegalStateException.class, () -> registry.register(this.move, HOLD));
    }

    @Test
    void register_should_reject_types_outside_the_list() {
        OrderRegistry<OrderBehavior<OrderContext>> registry = new OrderRegistry<>(registryOf(this.move));

        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.register(this.stop, HOLD));
        Assertions.assertNull(registry.find(this.stop));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.get(this.move));
    }

    @Test
    void behavior_should_run_on_the_unit_it_is_given() {
        OrderRegistry<OrderBehavior<OrderContext>> registry = new OrderRegistry<>(registryOf(this.move));
        OrderContext context = new OrderContext() {
            @Override
            public @NotNull Game getGame() {
                return Assertions.fail("The behavior does not read the game.");
            }

            @Override
            public @NotNull OrderSystem getOrders() {
                return Assertions.fail("The behavior does not read the order system.");
            }

            @Override
            public @NotNull MutableOrderTarget getScratchTarget() {
                return Assertions.fail("The behavior does not give orders.");
            }
        };
        Unit unit = new Unit(0);

        registry.register(this.move, WALK);
        registry.get(this.move).update(context, unit);

        Assertions.assertEquals(1, unit.getPositionX());
    }

    @Test
    void unit_type_table_should_keep_the_idle_order_of_a_type() {
        ContentRegistry content = new ContentRegistry();
        UnitType worker = new UnitType(ContentId.of("test", "worker"));
        UnitType wall = new UnitType(ContentId.of("test", "wall"));

        content.register(this.move);
        content.register(this.stop);
        content.register(worker, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.IDLE_ORDER, this.stop).build());
        content.register(wall);

        ContentDefinition definition = content.build();
        TypeTable<UnitType> units = GameContent.create(definition, PLAYER_COUNT).getTable(UnitType.KIND);

        Assertions.assertSame(this.stop, units.get(UnitProperties.IDLE_ORDER, worker));
        Assertions.assertNull(units.get(UnitProperties.IDLE_ORDER, wall));
        Assertions.assertEquals(TypeRegistry.NO_INDEX, units.getColumn(UnitProperties.IDLE_ORDER).get(units.indexOf(wall)));

        units.set(UnitProperties.IDLE_ORDER, worker, this.move);

        Assertions.assertEquals(definition.getTypes(OrderType.KIND).indexOf(this.move),
                                units.getColumn(UnitProperties.IDLE_ORDER).get(units.indexOf(worker)));
    }
}

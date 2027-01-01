package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the content order types of the engine orders ({@link StandardOrder}) in one namespace, which {@link StandardRuleset} gives its engine
 * behaviors to and the engine's command card shows.
 * <p>
 * {@link #create} makes a type for every engine order, which {@link #register} registers with the default definitions: the order's target kind,
 * interruptible and queueable. {@link #find} takes the types a content declares; the content needs only {@link StandardOrder#MOVE}.
 * {@link #getType} returns the type of an order the content declares, {@link #findType} tells whether it does.
 */
public final class StandardOrders {
    /**
     * Creates a {@link StandardOrders} instance with a new order type for every engine order in a namespace.
     *
     * @param namespace the namespace of the mod's content
     * @return the created {@link StandardOrders} instance
     * @throws IllegalArgumentException if the namespace is not valid
     */
    public static @NotNull StandardOrders create(@NotNull String namespace) {
        StandardOrder[] orders = StandardOrder.values();
        OrderType[] types = new OrderType[orders.length];

        for (int index = 0; index < types.length; index++) {
            types[index] = new OrderType(ContentId.of(namespace, orders[index].getName()));
        }

        return new StandardOrders(namespace, types);
    }

    /**
     * Creates a {@link StandardOrders} instance of the engine orders that a content declares in the namespace of its first order type named
     * {@code move}.
     *
     * @param schema the content with the order types registered
     * @return the created {@link StandardOrders} instance, or {@code null} if the content has no order type named {@code move}
     */
    public static @Nullable StandardOrders find(@NotNull ContentSchema schema) {
        for (OrderType type : schema.getTypes(OrderType.KIND).getTypes()) {
            if (type.getId().getName().equals(StandardOrder.MOVE.getName())) {
                return find(schema, type.getId().getNamespace());
            }
        }

        return null;
    }

    /**
     * Creates a {@link StandardOrders} instance of the engine orders that a content declares in a namespace.
     *
     * @param schema    the content with the order types registered
     * @param namespace the namespace of the order types
     * @return the created {@link StandardOrders} instance
     * @throws IllegalArgumentException if the content has no order type {@code move} in the namespace
     */
    public static @NotNull StandardOrders find(@NotNull ContentSchema schema, @NotNull String namespace) {
        TypeRegistry<OrderType> registry = schema.getTypes(OrderType.KIND);
        StandardOrder[] orders = StandardOrder.values();
        OrderType[] types = new OrderType[orders.length];

        for (int index = 0; index < types.length; index++) {
            types[index] = registry.find(ContentId.of(namespace, orders[index].getName()));
        }

        if (types[StandardOrder.MOVE.ordinal()] == null) {
            throw Exceptions.newIllegalArgumentException("The content has no order type {0}.", ContentId.of(namespace, StandardOrder.MOVE.getName()));
        }

        return new StandardOrders(namespace, types);
    }

    private final @NotNull String namespace;
    private final @Nullable OrderType @NotNull [] types;

    private StandardOrders(@NotNull String namespace, @Nullable OrderType @NotNull [] types) {
        this.namespace = namespace;
        this.types     = types;
    }

    /**
     * @return the declared order types in the order of {@link StandardOrder}
     */
    public @NotNull List<@NotNull OrderType> getTypes() {
        List<OrderType> declared = new ArrayList<>(this.types.length);

        for (OrderType type : this.types) {
            if (type != null) {
                declared.add(type);
            }
        }

        return List.copyOf(declared);
    }


    /**
     * Returns the order type of an engine order.
     *
     * @param order the engine order
     * @return the order type
     * @throws IllegalStateException if the content does not declare it
     */
    public @NotNull OrderType getType(@NotNull StandardOrder order) {
        OrderType type = this.findType(order);

        if (type == null) {
            throw Exceptions.newIllegalStateException("The content has no order type {0}.", ContentId.of(this.namespace, order.getName()));
        }

        return type;
    }

    /**
     * Finds the order type of an engine order.
     *
     * @param order the engine order
     * @return the order type, or {@code null} if the content does not declare it
     */
    public @Nullable OrderType findType(@NotNull StandardOrder order) {
        return this.types[order.ordinal()];
    }

    /**
     * Registers the declared order types in a content with their default definitions.
     *
     * @param content the open content registry of the mod
     * @throws IllegalArgumentException if a type is already registered
     * @throws IllegalStateException    if the registration is closed
     */
    public void register(@NotNull ContentRegistry content) {
        for (StandardOrder order : StandardOrder.values()) {
            OrderType type = this.findType(order);

            if (type != null) {
                content.register(type, new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.TARGET_KIND, order.getTargetKind()).build());
            }
        }
    }
}

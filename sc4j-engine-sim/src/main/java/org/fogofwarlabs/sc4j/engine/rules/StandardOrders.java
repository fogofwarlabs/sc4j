package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Names the content order types {@link StandardRuleset} gives its engine behaviors to: idle, guard, move, stop, attack, attack-move, patrol, hold
 * position, gather, return resources, build, load and unload. The order types are content of the mod's namespace with the default names
 * ({@code idle}, {@code guard}, {@code move}, {@code stop}, {@code attack}, {@code attack-move}, {@code patrol}, {@code hold-position},
 * {@code gather}, {@code return-resources}, {@code build}, {@code load}, {@code unload}).
 * <p>
 * {@link #find} takes them from a content that declares them; {@link #create} makes new ones, which {@link #register} registers with the
 * default definitions: target kind none for idle, guard, stop, hold position and return resources, point for attack-move, patrol, build and
 * unload, unit for attack, gather and load, point or unit for move; every order interruptible and queueable.
 */
public final class StandardOrders {
    /**
     * The default names in the order of {@link #getTypes()}.
     */
    private static final @NotNull List<@NotNull String> NAMES = List.of("idle", "guard", "move", "stop", "attack", "attack-move", "patrol",
                                                                        "hold-position", "gather", "return-resources", "build", "load",
                                                                        "unload");
    /**
     * The target kinds of the default definitions in the order of {@link #NAMES}.
     */
    private static final @NotNull List<@NotNull OrderTargetKind> TARGET_KINDS = List.of(
            OrderTargetKind.NONE, OrderTargetKind.NONE, OrderTargetKind.POINT_OR_UNIT, OrderTargetKind.NONE, OrderTargetKind.UNIT,
            OrderTargetKind.POINT, OrderTargetKind.POINT, OrderTargetKind.NONE, OrderTargetKind.UNIT, OrderTargetKind.NONE, OrderTargetKind.POINT,
            OrderTargetKind.UNIT, OrderTargetKind.POINT
    );
    /**
     * The default name of the move order type, whose namespace {@link #find(ContentSchema)} searches.
     */
    private static final @NotNull String MOVE_NAME = "move";

    /**
     * Creates a {@link StandardOrders} instance with new order types of the default names in a namespace.
     *
     * @param namespace the namespace of the mod's content
     * @return the created {@link StandardOrders} instance
     * @throws IllegalArgumentException if the namespace is not valid
     */
    public static @NotNull StandardOrders create(@NotNull String namespace) {
        OrderType[] types = new OrderType[NAMES.size()];

        for (int index = 0; index < types.length; index++) {
            types[index] = new OrderType(ContentId.of(namespace, NAMES.get(index)));
        }

        return new StandardOrders(types);
    }

    /**
     * Creates a {@link StandardOrders} instance of the order types of the default names that a content declares in the namespace of its first
     * order type named {@code move}.
     *
     * @param schema the content with the order types registered
     * @return the created {@link StandardOrders} instance, or {@code null} if the content has no {@code move} order type or its namespace lacks a default name
     */
    public static @Nullable StandardOrders find(@NotNull ContentSchema schema) {
        for (OrderType type : schema.getTypes(OrderType.KIND).getTypes()) {
            if (!type.getId().getName().equals(MOVE_NAME)) {
                continue;
            }

            try {
                return find(schema, type.getId().getNamespace());
            } catch (IllegalArgumentException exception) {
                return null;
            }
        }

        return null;
    }

    /**
     * Creates a {@link StandardOrders} instance of the order types of the default names in a namespace that a content declares.
     *
     * @param schema    the content with the order types registered
     * @param namespace the namespace of the order types
     * @return the created {@link StandardOrders} instance
     * @throws IllegalArgumentException if the content lacks an order type of a default name
     */
    public static @NotNull StandardOrders find(@NotNull ContentSchema schema, @NotNull String namespace) {
        OrderType[] types = new OrderType[NAMES.size()];

        for (int index = 0; index < types.length; index++) {
            ContentId id = ContentId.of(namespace, NAMES.get(index));
            OrderType type = schema.getTypes(OrderType.KIND).find(id);

            if (type == null) {
                throw Exceptions.newIllegalArgumentException("The content has no order type {0}.", id);
            }

            types[index] = type;
        }

        return new StandardOrders(types);
    }

    private final @NotNull OrderType @NotNull [] types;

    private StandardOrders(@NotNull OrderType @NotNull [] types) {
        this.types = types;
    }

    /**
     * @return the order types in the order of the default names: idle, guard, move, stop, attack, attack-move, patrol, hold position, gather, return resources, build, load, unload
     */
    public @NotNull List<@NotNull OrderType> getTypes() {
        return List.of(this.types);
    }

    /**
     * @return the idle order type, which has no behavior
     */
    public @NotNull OrderType getIdle() {
        return this.types[0];
    }

    /**
     * @return the guard order type, which attacks what comes near
     */
    public @NotNull OrderType getGuard() {
        return this.types[1];
    }

    /**
     * @return the move order type, also used for rally points
     */
    public @NotNull OrderType getMove() {
        return this.types[2];
    }

    /**
     * @return the stop order type
     */
    public @NotNull OrderType getStop() {
        return this.types[3];
    }

    /**
     * @return the attack order type, which attacks one target
     */
    public @NotNull OrderType getAttack() {
        return this.types[4];
    }

    /**
     * @return the attack-move order type, which moves and fights the enemies on the way
     */
    public @NotNull OrderType getAttackMove() {
        return this.types[5];
    }

    /**
     * @return the patrol order type
     */
    public @NotNull OrderType getPatrol() {
        return this.types[6];
    }

    /**
     * @return the hold position order type
     */
    public @NotNull OrderType getHoldPosition() {
        return this.types[7];
    }

    /**
     * @return the gather order type
     */
    public @NotNull OrderType getGather() {
        return this.types[8];
    }

    /**
     * @return the return resources order type, which carries a worker's load to a drop-off
     */
    public @NotNull OrderType getReturnResources() {
        return this.types[9];
    }

    /**
     * @return the build order type
     */
    public @NotNull OrderType getBuild() {
        return this.types[10];
    }

    /**
     * @return the load order type, which brings a unit and its target unit together and loads one into the other
     */
    public @NotNull OrderType getLoad() {
        return this.types[11];
    }

    /**
     * @return the unload order type, which sets a container's passengers down at a point
     */
    public @NotNull OrderType getUnload() {
        return this.types[12];
    }


    /**
     * Registers the order types in a content with their default definitions.
     *
     * @param content the open content registry of the mod
     * @throws IllegalArgumentException if a type is already registered
     * @throws IllegalStateException    if the registration is closed
     */
    public void register(@NotNull ContentRegistry content) {
        for (int index = 0; index < this.types.length; index++) {
            content.register(this.types[index],
                             new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.TARGET_KIND, TARGET_KINDS.get(index)).build());
        }
    }
}

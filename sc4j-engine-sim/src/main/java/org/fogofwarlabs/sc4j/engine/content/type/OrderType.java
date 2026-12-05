package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one order type: a kind of unit behavior. Its values are in the per-game order type table.
 */
public final class OrderType extends ContentType {
    /**
     * The kind of the order types.
     */
    public static final @NotNull ContentKind<OrderType> KIND = new ContentKind<>("orders", OrderType::new);

    /**
     * Creates an {@link OrderType} instance.
     *
     * @param id the content id
     */
    public OrderType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the order types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<OrderType> getKind() {
        return KIND;
    }
}

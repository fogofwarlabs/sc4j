package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one kind of capacity a player's units provide and use, such as supply or population ({@code UnitProperties.CAPACITY_PROVIDED},
 * {@code UnitProperties.CAPACITY_USED}). The engine registers no capacity kind.
 */
public final class CapacityKind extends ContentType {
    /**
     * The kind of the capacity kinds.
     */
    public static final @NotNull ContentKind<CapacityKind> KIND = new ContentKind<>("capacityKinds", CapacityKind::new);

    /**
     * Creates a {@link CapacityKind} instance.
     *
     * @param id the content id
     */
    public CapacityKind(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the capacity kinds, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<CapacityKind> getKind() {
        return KIND;
    }
}

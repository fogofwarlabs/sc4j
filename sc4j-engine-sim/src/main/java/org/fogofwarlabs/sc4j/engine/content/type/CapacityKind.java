package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one kind of capacity a player's units provide and use, such as supply, power or population: a unit type provides and uses an
 * amount of each kind ({@code UnitProperties.CAPACITY_PROVIDED}, {@code UnitProperties.CAPACITY_USED}), and the economy system holds what each
 * player has, per faction for a kind that counts per faction ({@code CapacityKindProperties.PER_FACTION}). The engine registers no capacity
 * kind; a mod registers its own.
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

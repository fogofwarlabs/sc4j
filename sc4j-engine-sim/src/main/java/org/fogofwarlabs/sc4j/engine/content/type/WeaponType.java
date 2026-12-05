package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one weapon type. Its values are in the per-game weapon type table.
 */
public final class WeaponType extends ContentType {
    /**
     * The kind of the weapon types.
     */
    public static final @NotNull ContentKind<WeaponType> KIND = new ContentKind<>("weapons", WeaponType::new);

    /**
     * Creates a {@link WeaponType} instance.
     *
     * @param id the content id
     */
    public WeaponType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the weapon types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<WeaponType> getKind() {
        return KIND;
    }
}

package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one kind of weapon damage, such as normal or explosive damage. A weapon type names its damage kind.
 */
public final class DamageKind extends ContentType {
    /**
     * The kind of the damage kinds.
     */
    public static final @NotNull ContentKind<DamageKind> KIND = new ContentKind<>("damageKinds", DamageKind::new);

    /**
     * Creates a {@link DamageKind} instance.
     *
     * @param id the content id
     */
    public DamageKind(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the damage kinds, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<DamageKind> getKind() {
        return KIND;
    }
}

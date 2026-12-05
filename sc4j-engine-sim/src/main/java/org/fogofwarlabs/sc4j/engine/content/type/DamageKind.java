package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one kind of weapon damage, such as normal or explosive damage. The mod registers its kinds in the content;
 * a weapon type names its kind, and the combat system of the mod decides what each kind does against each target.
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

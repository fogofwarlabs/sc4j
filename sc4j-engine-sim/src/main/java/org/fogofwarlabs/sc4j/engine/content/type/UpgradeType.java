package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one upgrade type: a research with levels. Its values are in the per-game upgrade type table.
 */
public final class UpgradeType extends ContentType {
    /**
     * The kind of the upgrade types.
     */
    public static final @NotNull ContentKind<UpgradeType> KIND = new ContentKind<>("upgrades", UpgradeType::new);

    /**
     * Creates an {@link UpgradeType} instance.
     *
     * @param id the content id
     */
    public UpgradeType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the upgrade types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<UpgradeType> getKind() {
        return KIND;
    }
}

package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one visual type: a sprite sheet with the animation set that plays its frames. Its values are in the per-game visual type table.
 */
public final class VisualType extends ContentType {
    /**
     * The kind of the visual types.
     */
    public static final @NotNull ContentKind<VisualType> KIND = new ContentKind<>("visuals", VisualType::new);

    /**
     * Creates a {@link VisualType} instance.
     *
     * @param id the content id
     */
    public VisualType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the visual types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<VisualType> getKind() {
        return KIND;
    }
}

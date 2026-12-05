package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one sound type: a sound effect the simulation asks to play. Its values are in the per-game sound type table.
 */
public final class SoundType extends ContentType {
    /**
     * The kind of the sound types.
     */
    public static final @NotNull ContentKind<SoundType> KIND = new ContentKind<>("sounds", SoundType::new);

    /**
     * Creates a {@link SoundType} instance.
     *
     * @param id the content id
     */
    public SoundType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the sound types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<SoundType> getKind() {
        return KIND;
    }
}

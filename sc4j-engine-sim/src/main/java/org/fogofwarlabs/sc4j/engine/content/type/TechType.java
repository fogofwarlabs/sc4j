package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one tech type: a one-time research, usually an ability. Its values are in the per-game tech type table.
 */
public final class TechType extends ContentType {
    /**
     * The kind of the tech types.
     */
    public static final @NotNull ContentKind<TechType> KIND = new ContentKind<>("techs", TechType::new);

    /**
     * Creates a {@link TechType} instance.
     *
     * @param id the content id
     */
    public TechType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the tech types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<TechType> getKind() {
        return KIND;
    }
}

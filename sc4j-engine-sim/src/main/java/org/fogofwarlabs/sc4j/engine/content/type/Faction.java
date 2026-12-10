package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one faction, the side a player plays. Its values are the faction properties ({@code FactionProperties}).
 */
public final class Faction extends ContentType {
    /**
     * The kind of the factions.
     */
    public static final @NotNull ContentKind<Faction> KIND = new ContentKind<>("factions", Faction::new);

    /**
     * Creates a {@link Faction} instance.
     *
     * @param id the content id
     */
    public Faction(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the factions, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<Faction> getKind() {
        return KIND;
    }
}

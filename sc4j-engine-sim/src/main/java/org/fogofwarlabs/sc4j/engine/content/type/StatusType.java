package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one kind of status a unit holds for a time, such as a slow or a damage over time
 * ({@link org.fogofwarlabs.sc4j.engine.status.StatusSystem}). A mod declares its status kinds as constants and registers them in its content;
 * data files cannot declare them. The engine declares none.
 */
public final class StatusType extends ContentType {
    /**
     * The kind of the status kinds; data files cannot declare status kinds.
     */
    public static final @NotNull ContentKind<StatusType> KIND = new ContentKind<>("statuses");

    /**
     * Creates a {@link StatusType} instance, for a status kind of a mod.
     *
     * @param id the content id
     */
    public StatusType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the status kinds, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<StatusType> getKind() {
        return KIND;
    }
}

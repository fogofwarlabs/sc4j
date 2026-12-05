package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one kind of resource that players gather and spend, such as gold or wood. The mod registers its kinds
 * in the content; costs in the type tables have one value per kind, in registration order, and the amounts each player
 * holds belong to the economy system.
 */
public final class ResourceKind extends ContentType {
    /**
     * The kind of the resource kinds.
     */
    public static final @NotNull ContentKind<ResourceKind> KIND = new ContentKind<>("resourceKinds", ResourceKind::new);

    /**
     * Creates a {@link ResourceKind} instance.
     *
     * @param id the content id
     */
    public ResourceKind(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the resource kinds, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<ResourceKind> getKind() {
        return KIND;
    }
}

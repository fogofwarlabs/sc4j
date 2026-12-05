package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Identifies one tag of unit types: a role a system reads, such as a worker or a resource depot. A unit type holds any number of tags in its
 * tag set ({@code UnitProperties.TAGS}); a weapon's target filter names tags too. Every content registers the engine tags first, in the order of
 * {@link #getEngineTags()}; a mod registers its own tags after them, in code or in the {@code unitTags} section of its content file.
 */
public final class UnitTag extends ContentType {
    /**
     * The kind of the unit tags.
     */
    public static final @NotNull ContentKind<UnitTag> KIND = new ContentKind<>("unitTags", UnitTag::new);

    /**
     * A unit that gathers resources and constructs structures.
     */
    public static final @NotNull UnitTag WORKER = new UnitTag(ContentId.of(ContentId.ENGINE_NAMESPACE, "worker"));
    /**
     * A structure: a unit placed on the grid that does not move and that units path around.
     */
    public static final @NotNull UnitTag STRUCTURE = new UnitTag(ContentId.of(ContentId.ENGINE_NAMESPACE, "structure"));
    /**
     * A unit that accepts the resources workers deliver.
     */
    public static final @NotNull UnitTag RESOURCE_DEPOT = new UnitTag(ContentId.of(ContentId.ENGINE_NAMESPACE, "resource-depot"));
    /**
     * A unit that holds resources workers gather.
     */
    public static final @NotNull UnitTag RESOURCE_CONTAINER = new UnitTag(ContentId.of(ContentId.ENGINE_NAMESPACE, "resource-container"));
    /**
     * A unit that reveals hidden units in its sight range.
     */
    public static final @NotNull UnitTag DETECTOR = new UnitTag(ContentId.of(ContentId.ENGINE_NAMESPACE, "detector"));

    private static final @NotNull List<@NotNull UnitTag> ENGINE_TAGS = List.of(WORKER, STRUCTURE, RESOURCE_DEPOT, RESOURCE_CONTAINER, DETECTOR);

    /**
     * @return the engine tags in the order every content registers them, so they have the same index in every content
     */
    public static @NotNull List<@NotNull UnitTag> getEngineTags() {
        return ENGINE_TAGS;
    }

    /**
     * Creates a {@link UnitTag} instance, for a tag of a mod.
     *
     * @param id the content id
     */
    public UnitTag(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the unit tags, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<UnitTag> getKind() {
        return KIND;
    }
}

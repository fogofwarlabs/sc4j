package org.fogofwarlabs.sc4j.engine.production;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the result of a site check ({@link PlacementRules#checkSite}). The engine verdicts are {@link #PLACEABLE}, {@link #NOT_BUILDABLE} and
 * {@link #BLOCKED}; a game creates the refusals of its own rules with {@link #ofRefusal} and keeps each as a constant.
 * {@snippet :
 * public static final PlacementVerdict TOO_CLOSE = PlacementVerdict.ofRefusal("my-mod:too-close-to-resources");
 *}
 * <p>
 * Verdicts are immutable and compare by identity.
 */
public final class PlacementVerdict {
    /**
     * The building can be placed on the site.
     */
    public static final @NotNull PlacementVerdict PLACEABLE = new PlacementVerdict("PLACEABLE", true);
    /**
     * The terrain under the site does not take buildings.
     */
    public static final @NotNull PlacementVerdict NOT_BUILDABLE = new PlacementVerdict("NOT_BUILDABLE", false);
    /**
     * A unit that cannot be pushed aside stands on the site.
     */
    public static final @NotNull PlacementVerdict BLOCKED = new PlacementVerdict("BLOCKED", false);

    /**
     * Creates a {@link PlacementVerdict} instance of a refusal defined by the game's own rules.
     *
     * @param name the name of the refusal, for diagnostics and for the game's own texts
     * @return the created {@link PlacementVerdict} instance
     */
    public static @NotNull PlacementVerdict ofRefusal(@NotNull String name) {
        return new PlacementVerdict(name, false);
    }

    private final @NotNull String name;
    private final boolean placeable;

    private PlacementVerdict(@NotNull String name, boolean placeable) {
        this.name      = name;
        this.placeable = placeable;
    }

    /**
     * @return the name of the verdict, for diagnostics and for the game's own texts
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the building can be placed on the site, {@code false} otherwise
     */
    public boolean isPlaceable() {
        return this.placeable;
    }


    /**
     * @return the name of the verdict
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}

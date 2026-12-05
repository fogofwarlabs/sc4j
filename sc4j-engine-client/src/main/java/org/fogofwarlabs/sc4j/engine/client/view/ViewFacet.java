package org.fogofwarlabs.sc4j.engine.client.view;

import org.jetbrains.annotations.NotNull;

/**
 * Names one facet of the unit views: an aspect of a unit that a system of the game keeps, read through the facet's own interface
 * ({@link UnitView#find}). The engine facets are the constants of {@link UnitFacets}; a game declares its own facets with {@link #of} and gives
 * the game view a factory for each ({@link StandardGameView.Builder#setFacet}), or replaces the factory of an engine facet. Facets compare by
 * identity.
 *
 * @param <T> the facet interface
 */
public final class ViewFacet<T extends UnitFacet> {
    /**
     * Creates a {@link ViewFacet} instance.
     *
     * @param <T>  the facet interface
     * @param name the name, for diagnostics
     * @param type the facet interface
     * @return the created {@link ViewFacet} instance
     */
    public static <T extends UnitFacet> @NotNull ViewFacet<T> of(@NotNull String name, @NotNull Class<T> type) {
        return new ViewFacet<>(name, type);
    }


    private final @NotNull String name;
    private final @NotNull Class<T> type;

    private ViewFacet(@NotNull String name, @NotNull Class<T> type) {
        this.name = name;
        this.type = type;
    }

    /**
     * @return the name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the facet interface
     */
    public @NotNull Class<T> getType() {
        return this.type;
    }


    /**
     * @return the name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}

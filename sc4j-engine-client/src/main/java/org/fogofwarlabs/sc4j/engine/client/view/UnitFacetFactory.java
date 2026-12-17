package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the facet of one unit for a {@link ViewFacet}. A game view creates the facet of each pool slot of the unit pool once, on first request,
 * and keeps it while the slot lives.
 *
 * @param <T> the facet interface
 */
@FunctionalInterface
public interface UnitFacetFactory<T extends UnitFacet> {
    /**
     * Creates the facet of a unit.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created facet, or {@code null} if the game gives no such facet
     */
    @Nullable T createFacet(@NotNull Game game, @NotNull Unit unit);
}

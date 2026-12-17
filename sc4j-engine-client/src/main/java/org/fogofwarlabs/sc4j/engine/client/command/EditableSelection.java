package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;

/**
 * A {@link Selection} that takes the local player's requests to change it. The engine default {@link OrderedSelection} changes at once; a
 * selection kept in the shared simulation state submits selection commands and shows the result once the game has run them.
 */
public interface EditableSelection extends Selection {
    /**
     * Selects one unit alone.
     *
     * @param unit the unit
     */
    void select(@NotNull Unit unit);

    /**
     * Selects the supplied units alone, in their order, up to the capacity; a unit listed twice is selected once.
     *
     * @param selected the units
     */
    void select(@NotNull Collection<? extends Unit> selected);

    /**
     * Removes a unit.
     *
     * @param unit the unit
     * @return {@code true} if the unit was selected, {@code false} otherwise
     */
    boolean remove(@NotNull Unit unit);
}

package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;

/**
 * Shows the units a local player has selected and takes the player's requests to change them, for example a press on a unit of the HUD's
 * selection display. The engine default {@link OrderedSelection} changes at once; a selection that is synchronized game state submits the
 * game's selection commands and shows the result when the game has run them.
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

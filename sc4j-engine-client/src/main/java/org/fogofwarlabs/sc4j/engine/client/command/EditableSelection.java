package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * A {@link Selection} that takes the local player's requests to change it. The engine default {@link OrderedSelection} changes at once; a
 * selection kept in the shared simulation state submits selection commands and shows the result once the game has run them.
 */
public interface EditableSelection extends Selection, StatePart {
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
     * Adds a unit after the selected ones.
     * <p>
     * The default selects the selected units and the unit ({@link #select(Collection)}).
     *
     * @param unit the unit
     * @return {@code true} if the unit was added, {@code false} if it is already selected or the selection is full
     */
    default boolean add(@NotNull Unit unit) {
        if (this.isFull() || this.contains(unit)) {
            return false;
        }

        List<Unit> units = new ArrayList<>(this.getUnits());

        units.add(unit);
        this.select(units);

        return true;
    }

    /**
     * Removes a unit.
     *
     * @param unit the unit
     * @return {@code true} if the unit was selected, {@code false} otherwise
     */
    boolean remove(@NotNull Unit unit);

    /**
     * Removes every unit.
     * <p>
     * The default selects no unit ({@link #select(Collection)}).
     */
    default void clear() {
        this.select(List.of());
    }

    /**
     * Saves the current values, between two ticks.
     *
     * @return the saved values
     * @implSpec Saves nothing, for a selection that is kept in the simulation state. A selection beside the simulation saves its units.
     */
    @Override
    default StatePart.@NotNull SavedValues saveValues() {
        return () -> {
        };
    }
}

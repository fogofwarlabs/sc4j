package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Shows the units a local player has selected, in selection order, each unit once and at most {@link #getCapacity} of them.
 * <p>
 * The engine default {@link OrderedSelection} changes by the client's own input; a mod that keeps the selection in the shared simulation state
 * supplies its own implementation. Its listeners ({@link #addListener}) hear each change.
 */
public interface Selection {
    /**
     * Receives the changes of a selection.
     */
    @FunctionalInterface
    interface Listener {
        /**
         * Called after the selection changed. A change that left the units as they were may be told as well.
         *
         * @param selection the changed selection
         */
        void onSelectionChanged(@NotNull Selection selection);
    }


    /**
     * @return the most units the selection holds
     */
    int getCapacity();

    /**
     * @return the selected units in selection order, a read-only list
     */
    @NotNull List<Unit> getUnits();

    /**
     * @return the number of selected units
     */
    int getSize();

    /**
     * @return {@code true} if no unit is selected, {@code false} otherwise
     */
    boolean isEmpty();

    /**
     * @return {@code true} if the selection holds {@link #getCapacity} units, {@code false} otherwise
     */
    boolean isFull();

    /**
     * Returns how often the selection changed. A change that left the units as they were may count as well.
     *
     * @return the number of changes since the selection was created
     */
    int getChangeCount();

    /**
     * Tells whether a unit is selected.
     *
     * @param unit the unit
     * @return {@code true} if the unit is selected, {@code false} otherwise
     */
    boolean contains(@NotNull Unit unit);


    /**
     * Adds a listener of the selection's changes, called after the listeners added before it.
     *
     * @param listener the listener
     */
    void addListener(@NotNull Listener listener);

    /**
     * Removes a listener of the selection's changes.
     *
     * @param listener the listener
     * @return {@code true} if the selection held the listener, {@code false} otherwise
     */
    boolean removeListener(@NotNull Listener listener);
}

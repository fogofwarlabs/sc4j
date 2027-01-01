package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Holds the units a local player has selected, in selection order, each unit once and at most {@link #getCapacity} of them. It changes at once by
 * the client's own input.
 * <p>
 * Each call that counts a change ({@link #getChangeCount}) tells the listeners once, in the order they were added; a listener added or removed
 * while they are called takes part from the next change on.
 */
public final class OrderedSelection implements EditableSelection {
    /**
     * The capacity of a selection that holds any number of units.
     */
    public static final int UNBOUNDED_CAPACITY = Integer.MAX_VALUE;

    private final @NotNull List<@NotNull Unit> units;
    private final @NotNull List<@NotNull Listener> listeners;

    private int capacity;
    private int changeCount;

    /**
     * Creates an empty {@link OrderedSelection} instance.
     *
     * @param capacity the most units the selection holds, or {@link #UNBOUNDED_CAPACITY}
     * @throws IllegalArgumentException if the capacity is not positive
     */
    public OrderedSelection(int capacity) {
        if (capacity <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid selection capacity: {0}", capacity);
        }

        this.units     = new ArrayList<>();
        this.listeners = new CopyOnWriteArrayList<>();

        this.capacity    = capacity;
        this.changeCount = 0;
    }

    /**
     * @return the most units the selection holds, {@link #UNBOUNDED_CAPACITY} for any number
     */
    @Override
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * Sets the most units the selection holds; the units past a smaller capacity are dropped from the end.
     *
     * @param capacity the most units the selection holds, or {@link #UNBOUNDED_CAPACITY}
     * @throws IllegalArgumentException if the capacity is not positive
     */
    public void setCapacity(int capacity) {
        if (capacity <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid selection capacity: {0}", capacity);
        }

        this.capacity = capacity;

        if (this.units.size() <= capacity) {
            return;
        }

        this.units.subList(capacity, this.units.size()).clear();
        this.changeCount++;

        this.notifyListeners();
    }

    /**
     * @return the selected units in selection order, a read-only view
     */
    @Override
    public @NotNull List<Unit> getUnits() {
        return Collections.unmodifiableList(this.units);
    }

    /**
     * @return the number of selected units
     */
    @Override
    public int getSize() {
        return this.units.size();
    }

    /**
     * @return {@code true} if no unit is selected, {@code false} otherwise
     */
    @Override
    public boolean isEmpty() {
        return this.units.isEmpty();
    }

    /**
     * @return {@code true} if the selection holds {@link #getCapacity} units, {@code false} otherwise
     */
    @Override
    public boolean isFull() {
        return this.units.size() >= this.capacity;
    }

    /**
     * Returns how often the selection changed. Each {@code select} and {@code clear} call counts, even one that left the units as they were;
     * {@code add}, {@code remove}, {@code retain} and {@code setCapacity} count only when they change the units.
     *
     * @return the number of changes since the selection was created
     */
    @Override
    public int getChangeCount() {
        return this.changeCount;
    }


    /**
     * Tells whether a unit is selected.
     *
     * @param unit the unit
     * @return {@code true} if the unit is selected, {@code false} otherwise
     */
    @Override
    public boolean contains(@NotNull Unit unit) {
        return this.units.contains(unit);
    }


    /**
     * Adds a listener of the selection's changes, called after the listeners added before it.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull Listener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener of the selection's changes.
     *
     * @param listener the listener
     * @return {@code true} if the selection held the listener, {@code false} otherwise
     */
    @Override
    public boolean removeListener(@NotNull Listener listener) {
        return this.listeners.remove(listener);
    }


    /**
     * Selects one unit alone.
     *
     * @param unit the unit
     */
    @Override
    public void select(@NotNull Unit unit) {
        this.units.clear();
        this.units.add(unit);
        this.changeCount++;

        this.notifyListeners();
    }

    /**
     * Selects the supplied units alone, in their order, up to the capacity; a unit listed twice is selected once.
     *
     * @param selected the units
     */
    @Override
    public void select(@NotNull Collection<? extends Unit> selected) {
        this.units.clear();

        for (Unit unit : selected) {
            this.append(unit);
        }

        this.changeCount++;

        this.notifyListeners();
    }

    /**
     * Adds a unit after the selected ones.
     *
     * @param unit the unit
     * @return {@code true} if the unit was added, {@code false} if it is already selected or the selection is full
     */
    @Override
    public boolean add(@NotNull Unit unit) {
        if (!this.append(unit)) {
            return false;
        }

        this.notifyListeners();

        return true;
    }

    /**
     * Adds units after the selected ones, in their order, up to the capacity.
     *
     * @param added the units
     */
    public void addAll(@NotNull Collection<? extends Unit> added) {
        int previousChangeCount = this.changeCount;

        for (Unit unit : added) {
            this.append(unit);
        }

        if (this.changeCount != previousChangeCount) {
            this.notifyListeners();
        }
    }

    /**
     * Removes a unit.
     *
     * @param unit the unit
     * @return {@code true} if the unit was selected, {@code false} otherwise
     */
    @Override
    public boolean remove(@NotNull Unit unit) {
        boolean removed = this.units.remove(unit);

        if (removed) {
            this.changeCount++;

            this.notifyListeners();
        }

        return removed;
    }

    /**
     * Adds a unit that is not selected, or removes one that is.
     *
     * @param unit the unit
     * @return {@code true} if the unit is selected afterwards, {@code false} otherwise
     */
    public boolean toggle(@NotNull Unit unit) {
        if (this.remove(unit)) {
            return false;
        }

        return this.add(unit);
    }

    /**
     * Keeps only the units that pass a test.
     *
     * @param test the test
     * @return {@code true} if a unit was removed, {@code false} otherwise
     */
    public boolean retain(@NotNull Predicate<? super Unit> test) {
        boolean removed = this.units.removeIf(test.negate());

        if (removed) {
            this.changeCount++;

            this.notifyListeners();
        }

        return removed;
    }

    /**
     * Removes every unit.
     */
    @Override
    public void clear() {
        this.units.clear();
        this.changeCount++;

        this.notifyListeners();
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the selected units. The restore selects them alone.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        List<Unit> selected = List.copyOf(this.units);

        return () -> this.select(selected);
    }

    /**
     * Adds a unit after the selected ones and counts the change, without telling the listeners.
     *
     * @param unit the unit
     * @return {@code true} if the unit was added, {@code false} if it is already selected or the selection is full
     */
    private boolean append(@NotNull Unit unit) {
        if (this.isFull() || this.units.contains(unit)) {
            return false;
        }

        this.units.add(unit);
        this.changeCount++;

        return true;
    }

    private void notifyListeners() {
        for (Listener listener : this.listeners) {
            listener.onSelectionChanged(this);
        }
    }
}

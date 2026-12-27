package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Tests that the default {@link EditableSelection#add} and {@link EditableSelection#clear} request their changes as selections.
 */
final class EditableSelectionTest {
    private static final int CAPACITY = 2;

    /**
     * Changes only through its {@code select} methods and counts them.
     */
    private static final class SelectingOnly implements EditableSelection {
        private final @NotNull List<@NotNull Unit> units;

        private int selects;

        private SelectingOnly() {
            this.units = new ArrayList<>();

            this.selects = 0;
        }

        @Override
        public int getCapacity() {
            return CAPACITY;
        }

        @Override
        public @NotNull List<Unit> getUnits() {
            return Collections.unmodifiableList(this.units);
        }

        @Override
        public int getSize() {
            return this.units.size();
        }

        @Override
        public boolean isEmpty() {
            return this.units.isEmpty();
        }

        @Override
        public boolean isFull() {
            return this.units.size() >= CAPACITY;
        }

        @Override
        public int getChangeCount() {
            return this.selects;
        }

        @Override
        public boolean contains(@NotNull Unit unit) {
            return this.units.contains(unit);
        }

        @Override
        public void addListener(@NotNull Listener listener) {
        }

        @Override
        public boolean removeListener(@NotNull Listener listener) {
            return false;
        }

        @Override
        public void select(@NotNull Unit unit) {
            this.select(List.of(unit));
        }

        @Override
        public void select(@NotNull Collection<? extends Unit> selected) {
            this.units.clear();
            this.units.addAll(selected);
            this.selects++;
        }

        @Override
        public boolean remove(@NotNull Unit unit) {
            return false;
        }
    }

    @Test
    void add_and_clear_should_select_the_changed_units() {
        SelectingOnly selection = new SelectingOnly();
        Unit first = new Unit(1);
        Unit second = new Unit(2);
        Unit third = new Unit(3);

        Assertions.assertTrue(selection.add(first));
        Assertions.assertTrue(selection.add(second));
        Assertions.assertFalse(selection.add(second), "a selected unit is not added again");
        Assertions.assertFalse(selection.add(third), "a full selection adds nothing");
        Assertions.assertEquals(List.of(first, second), selection.getUnits());
        Assertions.assertEquals(2, selection.selects);

        selection.clear();

        Assertions.assertTrue(selection.isEmpty());
        Assertions.assertEquals(3, selection.selects);
    }
}

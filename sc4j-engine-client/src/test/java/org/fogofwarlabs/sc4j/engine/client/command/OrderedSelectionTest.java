package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the ordered selection and the control groups that store it: units are kept once, in order and within the selection capacity, which a
 * game sets or leaves unbounded; both take lists of a game's own unit class.
 */
final class OrderedSelectionTest {
    private static final int GROUPS = 10;

    /**
     * A game's own unit class.
     */
    private static final class GameUnit extends Unit {
        private GameUnit(int index) {
            super(index);
        }
    }

    @Test
    void selection_and_control_groups_keep_units_once_within_capacity() {
        OrderedSelection selection = new OrderedSelection(2);
        ControlGroups groups = new ControlGroups(GROUPS);
        Unit first = new Unit(1);
        Unit second = new Unit(2);
        Unit third = new Unit(3);

        selection.select(List.of(first, first, second, third));

        Assertions.assertEquals(List.of(first, second), selection.getUnits());
        Assertions.assertTrue(selection.isFull());
        Assertions.assertFalse(selection.add(third));
        Assertions.assertFalse(selection.toggle(first));
        Assertions.assertTrue(selection.toggle(third));

        groups.assign(1, selection.getUnits());
        selection.select(first);
        groups.add(1, selection.getUnits());

        Assertions.assertEquals(List.of(second, third, first), groups.getUnits(1));
        Assertions.assertFalse(groups.recall(2, selection), "an empty group keeps the selection");
        Assertions.assertTrue(groups.recall(1, selection));
        Assertions.assertEquals(List.of(second, third), selection.getUnits(), "the recall stops at the capacity");

        groups.retain(unit -> unit != third);
        selection.retain(unit -> unit != second);

        Assertions.assertEquals(List.of(second, first), groups.getUnits(1));
        Assertions.assertEquals(List.of(third), selection.getUnits());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new OrderedSelection(0));
    }

    @Test
    void selection_and_control_groups_take_lists_of_a_games_own_unit_class() {
        OrderedSelection selection = new OrderedSelection(OrderedSelection.UNBOUNDED_CAPACITY);
        EditableSelection editable = selection;
        ControlGroups groups = new ControlGroups(GROUPS);
        GameUnit first = new GameUnit(1);
        GameUnit second = new GameUnit(2);
        List<GameUnit> units = List.of(first, second);

        editable.select(units);
        selection.addAll(List.of(second, new GameUnit(3)));
        groups.assign(0, units);
        groups.add(0, List.of(second));

        Assertions.assertEquals(3, selection.getSize(), "a unit listed twice is selected once");
        Assertions.assertEquals(List.of(first, second), groups.getUnits(0));

        selection.clear();

        Assertions.assertTrue(groups.recall(0, editable), "a group recalls into any editable selection");
        Assertions.assertEquals(List.of(first, second), selection.getUnits());
    }

    @Test
    void set_capacity_should_drop_the_units_past_a_smaller_capacity() {
        OrderedSelection selection = new OrderedSelection(OrderedSelection.UNBOUNDED_CAPACITY);
        Unit first = new Unit(1);
        Unit second = new Unit(2);
        Unit third = new Unit(3);

        selection.select(List.of(first, second, third));

        int changes = selection.getChangeCount();

        Assertions.assertFalse(selection.isFull(), "an unbounded selection is never full");

        selection.setCapacity(2);

        Assertions.assertEquals(List.of(first, second), selection.getUnits());
        Assertions.assertTrue(selection.isFull());
        Assertions.assertNotEquals(changes, selection.getChangeCount(), "dropping units changes the selection");
        Assertions.assertThrows(IllegalArgumentException.class, () -> selection.setCapacity(0));
    }
}
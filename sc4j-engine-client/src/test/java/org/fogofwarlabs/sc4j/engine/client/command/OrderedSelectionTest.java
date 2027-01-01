package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that {@link OrderedSelection} and {@link ControlGroups} keep units once, in order and within the selection capacity, take lists of a
 * game's own unit class and tell the selection's listeners of its changes.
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
    void a_selection_goes_back_to_its_saved_units() {
        OrderedSelection selection = new OrderedSelection(2);
        Unit first = new Unit(1);
        Unit second = new Unit(2);

        selection.select(List.of(second, first));

        StatePart.SavedValues saved = selection.saveValues();

        for (int count = 0; count < 2; count++) {
            selection.select(new Unit(3));
            saved.restore();

            Assertions.assertEquals(List.of(second, first), selection.getUnits());
        }
    }

    @Test
    void control_groups_go_back_to_their_saved_units() {
        ControlGroups groups = new ControlGroups(GROUPS);
        Unit first = new Unit(1);
        Unit second = new Unit(2);

        groups.assign(0, List.of(second, first));

        StatePart.SavedValues saved = groups.saveValues();

        groups.assign(0, List.of(first));
        groups.assign(1, List.of(second));
        saved.restore();

        Assertions.assertEquals(List.of(second, first), groups.getUnits(0));
        Assertions.assertEquals(List.of(), groups.getUnits(1));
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

    @Test
    void listeners_hear_each_changing_call_once_in_the_order_they_were_added() {
        OrderedSelection selection = new OrderedSelection(2);
        List<String> heard = new ArrayList<>();
        Selection.Listener first = changed -> heard.add("first " + changed.getSize());
        Selection.Listener second = changed -> heard.add("second " + changed.getSize());
        Unit unit = new Unit(1);

        selection.addListener(first);
        selection.addListener(second);
        selection.select(List.of(unit, new Unit(2), new Unit(3)));
        selection.addAll(List.of(new Unit(4)));
        selection.remove(new Unit(5));
        selection.retain(kept -> kept == unit);

        Assertions.assertEquals(List.of("first 2", "second 2", "first 1", "second 1"), heard, "a call that changes nothing tells nothing");
        Assertions.assertTrue(selection.removeListener(first));
        Assertions.assertFalse(selection.removeListener(first), "a removed listener is held no more");

        heard.clear();
        selection.clear();

        Assertions.assertEquals(List.of("second 0"), heard);
    }
}
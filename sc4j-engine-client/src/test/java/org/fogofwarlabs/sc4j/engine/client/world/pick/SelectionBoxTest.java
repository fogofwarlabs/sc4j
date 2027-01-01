package org.fogofwarlabs.sc4j.engine.client.world.pick;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.*;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.projection.IsometricProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that {@link SelectionBox} selects by click, Shift click, box and double press by the selection rules and the game's filter in the square
 * and isometric projections, and that {@link WorldPicker} gives the pointed unit or position.
 */
final class SelectionBoxTest {
    private static final int SCREEN_WIDTH = 800;
    private static final int SCREEN_HEIGHT = 600;

    private static final float SCOUT_X = 400;
    private static final float SCOUT_Y = 144;
    private static final float GROUND_X = 700;
    private static final float GROUND_Y = 500;
    private static final float KEEP_X = 208;
    private static final float KEEP_Y = 208;

    private static final int CAPACITY = 12;
    private static final int TICKS = 4;

    private static final int ISOMETRIC_TILE_WIDTH = 64;
    private static final int ISOMETRIC_TILE_HEIGHT = 32;

    private static final float BOX_HALF_SIZE = 20;
    private static final float KEEP_BOX_HALF_SIZE = 40;
    private static final float SCOUT_BOX_HALF_SIZE = 30;

    /**
     * Rules of a game that lets the player select nothing.
     */
    private static final @NotNull SelectionRules<Unit> NOTHING_LISTED = new SelectionRules<>() {
        @Override
        public @NotNull Unit getMainUnit(@NotNull Unit unit) {
            return unit;
        }

        @Override
        public boolean isListable(@NotNull Unit unit) {
            return false;
        }

        @Override
        public boolean canJoinMultipleSelection(@NotNull Unit unit) {
            return true;
        }

        @Override
        public int getReplacementKey(@NotNull Unit unit) {
            return 0;
        }

        @Override
        public boolean isSameKind(@NotNull Unit unit, @NotNull Unit clicked) {
            return true;
        }
    };

    /**
     * Chooses no unit of a box.
     */
    private static final class EmptyBoxFilter extends SelectionFilter<Unit> {
        private EmptyBoxFilter(int capacity, @NotNull SelectionRules<Unit> rules) {
            super(capacity, rules);
        }

        /**
         * Chooses the units of a box: none.
         *
         * @param listed the units inside the box, in the game's search order
         * @return an empty list
         */
        @Override
        public @NotNull List<Unit> filterBox(@NotNull List<Unit> listed) {
            return List.of();
        }
    }

    private static void click(@NotNull SelectionBox box, @NotNull PointerCapture capture, float x, float y, int modifiers) {
        box.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, modifiers, x, y, false));
        capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, modifiers, x, y));
    }

    private static void doubleClick(@NotNull SelectionBox box, @NotNull PointerCapture capture, float x, float y) {
        click(box, capture, x, y, 0);
        box.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, true));
        capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    private static void drag(@NotNull SelectionBox box, @NotNull PointerCapture capture,
                             float startX, float startY,
                             float endX, float endY,
                             int modifiers) {
        box.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, modifiers, startX, startY, false));
        capture.handleInput(InputEvent.createPointerMoved(endX, endY));

        Assertions.assertTrue(box.isDragging());

        capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, modifiers, endX, endY));

        Assertions.assertFalse(box.isDragging());
    }

    @Test
    void selection_box_selects_by_click_shift_click_box_and_double_press_by_the_rules() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        WorldPicker picker = new WorldPicker(view, camera);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        PointerCapture capture = new PointerCapture();
        SelectionBox box = new SelectionBox(view, picker, selection, capture);
        int shift = KeyModifier.SHIFT.getMask();

        skirmish.runTicks(TICKS);
        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);

        Unit scout = view.findUnitAt((int) SCOUT_X, (int) SCOUT_Y);
        Unit keep = view.findUnitAt((int) KEEP_X, (int) KEEP_Y);

        Assertions.assertNotNull(scout);
        Assertions.assertNotNull(keep);
        Assertions.assertSame(view.findLocalPlayer(), view.getUnitView(scout).findOwner());
        Assertions.assertNotSame(view.findLocalPlayer(), view.getUnitView(keep).findOwner());

        click(box, capture, SCOUT_X, SCOUT_Y, 0);

        Assertions.assertEquals(List.of(scout), selection.getUnits());

        click(box, capture, KEEP_X, KEEP_Y, shift);

        Assertions.assertEquals(List.of(scout), selection.getUnits(), "Shift adds no other player's unit to the player's units");

        click(box, capture, SCOUT_X, SCOUT_Y, shift);

        Assertions.assertTrue(selection.isEmpty(), "Shift removes a selected unit");

        click(box, capture, KEEP_X, KEEP_Y, 0);

        Assertions.assertEquals(List.of(keep), selection.getUnits(), "a click selects another player's unit alone");

        click(box, capture, SCOUT_X, SCOUT_Y, shift);

        Assertions.assertEquals(List.of(keep), selection.getUnits(), "nothing joins another player's unit");

        click(box, capture, GROUND_X, GROUND_Y, 0);

        Assertions.assertTrue(selection.isEmpty());

        drag(box, capture, KEEP_X - KEEP_BOX_HALF_SIZE, KEEP_Y - KEEP_BOX_HALF_SIZE, KEEP_X + KEEP_BOX_HALF_SIZE, KEEP_Y + KEEP_BOX_HALF_SIZE, 0);

        Assertions.assertEquals(1, selection.getSize(), "a box without the player's units selects one other unit alone");
        Assertions.assertNotSame(view.findLocalPlayer(), view.getUnitView(selection.getUnits().getFirst()).findOwner());

        drag(box, capture,
             SCOUT_X - SCOUT_BOX_HALF_SIZE, SCOUT_Y - SCOUT_BOX_HALF_SIZE,
             SCOUT_X + SCOUT_BOX_HALF_SIZE, SCOUT_Y + SCOUT_BOX_HALF_SIZE,
             0);

        Assertions.assertEquals(List.of(scout), selection.getUnits(), "the player's units win over other units");

        drag(box, capture, KEEP_X - KEEP_BOX_HALF_SIZE, KEEP_Y - KEEP_BOX_HALF_SIZE, KEEP_X + KEEP_BOX_HALF_SIZE, KEEP_Y + KEEP_BOX_HALF_SIZE, shift);

        Assertions.assertEquals(List.of(scout), selection.getUnits(), "Shift adds no other player's unit by a box either");

        doubleClick(box, capture, KEEP_X, KEEP_Y);

        Assertions.assertEquals(List.of(keep), selection.getUnits(), "a double press keeps the clicked unit first");

        doubleClick(box, capture, SCOUT_X, SCOUT_Y);

        Assertions.assertEquals(List.of(scout), selection.getUnits(), "the shown units of the scout's kind");

        CommandTarget unitTarget = picker.pick(SCOUT_X, SCOUT_Y);
        CommandTarget groundTarget = picker.pick(GROUND_X, GROUND_Y);

        Assertions.assertNotNull(unitTarget);
        Assertions.assertSame(scout, unitTarget.findUnit());
        Assertions.assertNotNull(groundTarget);
        Assertions.assertNull(groundTarget.findUnit());
        Assertions.assertEquals((int) GROUND_X, groundTarget.getX());
        Assertions.assertNull(picker.pick(SCREEN_WIDTH, 0), "outside the world view");
    }

    @Test
    void selection_box_selects_by_a_game_s_own_rules() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        PointerCapture capture = new PointerCapture();
        SelectionBox box = new SelectionBox(view, new WorldPicker(view, camera), selection, capture, NOTHING_LISTED);

        skirmish.runTicks(TICKS);
        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);

        click(box, capture, SCOUT_X, SCOUT_Y, 0);
        drag(box, capture,
             SCOUT_X - SCOUT_BOX_HALF_SIZE, SCOUT_Y - SCOUT_BOX_HALF_SIZE,
             SCOUT_X + SCOUT_BOX_HALF_SIZE, SCOUT_Y + SCOUT_BOX_HALF_SIZE,
             0);
        doubleClick(box, capture, SCOUT_X, SCOUT_Y);

        Assertions.assertTrue(selection.isEmpty());
    }

    @Test
    void selection_box_and_picker_find_units_through_the_isometric_projection() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        int tileSize = view.getTerrain().getTileGrid().getCellWidth();
        IsometricProjection projection = new IsometricProjection(tileSize, ISOMETRIC_TILE_WIDTH, ISOMETRIC_TILE_HEIGHT);
        Camera camera = new Camera(projection, view.getMapWidth(), view.getMapHeight());
        WorldPicker picker = new WorldPicker(view, camera);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        PointerCapture capture = new PointerCapture();
        SelectionBox box = new SelectionBox(view, picker, selection, capture);

        skirmish.runTicks(TICKS);
        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);

        Unit scout = view.findUnitAt((int) SCOUT_X, (int) SCOUT_Y);

        Assertions.assertNotNull(scout);

        camera.centerOn(view.getUnitView(scout).getX(), view.getUnitView(scout).getY());

        float scoutX = (projection.toProjectedX(view.getUnitView(scout).getX(), view.getUnitView(scout).getY()) - camera.getX()) * camera.getZoom();
        float scoutY = (projection.toProjectedY(view.getUnitView(scout).getX(), view.getUnitView(scout).getY()) - camera.getY()) * camera.getZoom();

        Assertions.assertEquals(view.getUnitView(scout).getX(), picker.toWorldX(scoutX, scoutY), 1);
        Assertions.assertEquals(view.getUnitView(scout).getY(), picker.toWorldY(scoutX, scoutY), 1);
        Assertions.assertSame(scout, picker.pickUnit(scoutX, scoutY), "the unit shown under the pointer");

        click(box, capture, scoutX, scoutY, 0);

        Assertions.assertEquals(List.of(scout), selection.getUnits());

        click(box, capture, SCREEN_WIDTH - 1, SCREEN_HEIGHT - 1, 0);

        Assertions.assertTrue(selection.isEmpty());

        drag(box, capture, scoutX - BOX_HALF_SIZE, scoutY - BOX_HALF_SIZE, scoutX + BOX_HALF_SIZE, scoutY + BOX_HALF_SIZE, 0);

        Assertions.assertEquals(List.of(scout), selection.getUnits(), "a screen box selects what it shows");
    }

    @Test
    void selection_box_keeps_the_pointer_in_the_world_view_while_it_is_pressed() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        PointerCapture capture = new PointerCapture();
        SelectionBox box = new SelectionBox(view, new WorldPicker(view, camera), new OrderedSelection(CAPACITY), capture);

        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);
        box.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, GROUND_X, GROUND_Y, false));

        Assertions.assertEquals(PointerClip.of(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT), capture.findClip());

        capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, GROUND_X, GROUND_Y));

        Assertions.assertNull(capture.findClip());
    }

    @Test
    void selection_box_chooses_a_box_through_the_filter_of_the_game_s_factory() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        PointerCapture capture = new PointerCapture();
        StandardSelectionRules rules = new StandardSelectionRules(view);
        List<Integer> capacities = new ArrayList<>();
        SelectionFilter.Factory<Unit> factory = (capacity, given) -> {
            capacities.add(capacity);

            Assertions.assertSame(rules, given);

            return new EmptyBoxFilter(capacity, given);
        };
        SelectionBox box = new SelectionBox(view, new WorldPicker(view, camera), selection, capture, rules, factory);

        skirmish.runTicks(TICKS);
        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);

        Unit scout = view.findUnitAt((int) SCOUT_X, (int) SCOUT_Y);

        Assertions.assertNotNull(scout);

        click(box, capture, SCOUT_X, SCOUT_Y, 0);
        drag(box, capture,
             SCOUT_X - SCOUT_BOX_HALF_SIZE, SCOUT_Y - SCOUT_BOX_HALF_SIZE,
             SCOUT_X + SCOUT_BOX_HALF_SIZE, SCOUT_Y + SCOUT_BOX_HALF_SIZE,
             0);

        Assertions.assertEquals(List.of(scout), selection.getUnits(), "a box the filter empties keeps the selection");

        selection.setCapacity(1);
        selection.clear();
        drag(box, capture,
             SCOUT_X - SCOUT_BOX_HALF_SIZE, SCOUT_Y - SCOUT_BOX_HALF_SIZE,
             SCOUT_X + SCOUT_BOX_HALF_SIZE, SCOUT_Y + SCOUT_BOX_HALF_SIZE,
             0);

        Assertions.assertTrue(selection.isEmpty());
        Assertions.assertEquals(List.of(CAPACITY, 1), capacities, "the factory creates the filter again for the new capacity");
    }
}

package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.view.CombatView;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas.Drawing;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas.Kind;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionDrag;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that {@link SelectionLayer} draws the bars of the selected units, and with damaged unit bars shown also the bars of the damaged units the
 * local player sees, each unit's bars once.
 */
final class SelectionLayerTest {
    private static final int FIRST_X = 96;
    private static final int SECOND_X = 192;
    private static final int THIRD_X = 288;
    private static final int UNIT_Y = 96;

    private static final int FOGGED_X = 448;
    private static final int FOGGED_Y = 448;

    /**
     * A selection drag that never runs.
     */
    private static final @NotNull SelectionDrag NO_DRAG = new SelectionDrag() {
        @Override
        public boolean isDragging() {
            return false;
        }

        @Override
        public float getLeft() {
            return 0;
        }

        @Override
        public float getTop() {
            return 0;
        }

        @Override
        public float getRight() {
            return 0;
        }

        @Override
        public float getBottom() {
            return 0;
        }
    };

    /**
     * Finds the left edges of the bars drawn: one empty part for each unit's hit points.
     */
    private static @NotNull List<@NotNull Float> findBarLefts(@NotNull RecordingCanvas canvas) {
        List<Float> lefts = new ArrayList<>();

        for (Drawing drawing : canvas.findDrawings(Kind.FILL, StatusBar.DEFAULT_EMPTY_COLOR)) {
            lefts.add(drawing.getLeft());
        }

        return lefts;
    }

    private static @NotNull CombatView findCombat(@NotNull UnitView unitView) {
        CombatView combat = unitView.find(UnitFacets.COMBAT);

        Assertions.assertNotNull(combat, "the unit's combat state");

        return combat;
    }

    private static void damage(@NotNull ShapeWorldScenario world, @NotNull Unit unit) {
        CombatSystem combat = world.getGame().getSystem(CombatSystem.KEY);

        combat.setHitPoints(unit, combat.getMaximumHitPoints(unit) / 2);
    }

    @Test
    void the_layer_draws_the_bars_of_selected_units_only_by_default() {
        ShapeWorldScenario world = new ShapeWorldScenario();
        GameView view = world.getView();
        Unit damaged = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getScenario().getSpearman(), FIRST_X, UNIT_Y);
        Unit selected = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getScenario().getSpearman(), SECOND_X, UNIT_Y);
        RecordingCanvas canvas = world.getCanvas();
        OrderedSelection selection = new OrderedSelection(OrderedSelection.UNBOUNDED_CAPACITY);

        damage(world, damaged);
        selection.select(selected);

        new SelectionLayer(canvas, view, selection, NO_DRAG).draw(world.getViewport());

        Assertions.assertEquals(List.of((float) view.getUnitView(selected).getLeft()), findBarLefts(canvas));
    }

    @Test
    void the_layer_draws_the_bars_of_damaged_units_once() {
        ShapeWorldScenario world = new ShapeWorldScenario();
        GameView view = world.getView();
        Unit damaged = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getScenario().getSpearman(), FIRST_X, UNIT_Y);
        Unit selected = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getScenario().getSpearman(), SECOND_X, UNIT_Y);
        Unit unhurt = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getScenario().getSpearman(), THIRD_X, UNIT_Y);
        RecordingCanvas canvas = world.getCanvas();
        OrderedSelection selection = new OrderedSelection(OrderedSelection.UNBOUNDED_CAPACITY);
        SelectionLayer layer = new SelectionLayer(canvas, view, selection, NO_DRAG);
        UnitView damagedView = view.getUnitView(damaged);
        UnitView selectedView = view.getUnitView(selected);

        damage(world, damaged);
        damage(world, selected);
        selection.select(selected);

        layer.setDamagedUnitBarsShown(true);
        layer.draw(world.getViewport());

        Assertions.assertEquals(List.of((float) damagedView.getLeft(), (float) selectedView.getLeft()), findBarLefts(canvas));
        Assertions.assertEquals(2, canvas.findDrawings(Kind.FILL, StatusBar.DEFAULT_WOUNDED_COLOR).size(), "the hit points of the wounded units");
        Assertions.assertFalse(StatusBar.isFull(findCombat(damagedView)));
        Assertions.assertTrue(StatusBar.isFull(findCombat(view.getUnitView(unhurt))), "a unit at its full points shows no bars");
    }

    @Test
    void the_layer_draws_no_bars_of_damaged_units_the_local_player_does_not_see() {
        ShapeWorldScenario world = new ShapeWorldScenario(true);
        GameView view = world.getView();
        Player local = view.findLocalPlayer();
        Unit seen = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getScenario().getSpearman(), FIRST_X, UNIT_Y);
        Unit fogged = world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, world.getScenario().getSpearman(), FOGGED_X, FOGGED_Y);
        RecordingCanvas canvas = world.getCanvas();
        SelectionLayer layer = new SelectionLayer(canvas, view, new OrderedSelection(OrderedSelection.UNBOUNDED_CAPACITY), NO_DRAG);

        world.updateSight(seen);
        damage(world, seen);
        damage(world, fogged);

        Assertions.assertNotNull(local);
        Assertions.assertTrue(view.isUnitVisible(local, seen));
        Assertions.assertFalse(view.isUnitVisible(local, fogged), "the neutral unit lies in the fog");

        layer.setDamagedUnitBarsShown(true);
        layer.draw(world.getViewport());

        Assertions.assertEquals(List.of((float) view.getUnitView(seen).getLeft()), findBarLefts(canvas));
    }
}

package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.SelectionFilter;
import org.fogofwarlabs.sc4j.engine.client.command.SelectionRules;
import org.fogofwarlabs.sc4j.engine.client.command.StandardSelectionRules;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that {@link StandardScreenSelection} takes a game's selection rules, capacity and filter, and that its update drops a selected unit that
 * dies.
 */
final class StandardScreenSelectionTest {
    private static final int TICKS = 8;
    private static final int DYING_TIME = 4;
    private static final int CAPACITY = 3;

    @Test
    void update_should_drop_a_selected_unit_that_dies() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();

        skirmish.runTicks(TICKS);

        GameView view = skirmish.getView();
        Player local = view.findLocalPlayer();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        StandardScreenSelection selection = new StandardScreenSelection(view, camera, new PointerCapture());
        Unit unit = null;

        for (Unit candidate : view.getUnits()) {
            if (candidate.findOwner() == local) {
                unit = candidate;

                break;
            }
        }

        Assertions.assertNotNull(unit);

        selection.getSelection().select(unit);
        selection.update();

        Assertions.assertTrue(selection.getSelection().contains(unit));

        skirmish.getSession().getGame().getUnitLifecycle().remove(unit, RemovalCause.DEATH, DYING_TIME);
        selection.update();

        Assertions.assertTrue(view.getDyingUnits().contains(unit));
        Assertions.assertFalse(selection.getSelection().contains(unit));
    }

    @Test
    void standard_screen_selection_takes_the_game_s_rules_capacity_and_filter_factory() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        SelectionRules<Unit> rules = new StandardSelectionRules(view);
        List<SelectionRules<Unit>> created = new ArrayList<>();
        SelectionFilter.Factory<Unit> factory = (capacity, given) -> {
            created.add(given);

            Assertions.assertEquals(CAPACITY, capacity);

            return new SelectionFilter<>(capacity, given);
        };
        StandardScreenSelection selection = new StandardScreenSelection(view, camera, new PointerCapture(), rules, CAPACITY, factory);

        Assertions.assertEquals(CAPACITY, selection.getSelection().getCapacity());
        Assertions.assertEquals(List.of(rules), created, "the box creates its filter with the game's rules");
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new StandardScreenSelection(view, camera, new PointerCapture(), rules, 0, SelectionFilter::new));
    }
}

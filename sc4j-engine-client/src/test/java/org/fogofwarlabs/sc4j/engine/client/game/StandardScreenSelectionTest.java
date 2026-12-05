package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the upkeep of the engine selection of a game screen: a selected unit that dies leaves the selection while it still plays its death.
 */
final class StandardScreenSelectionTest {
    private static final int TICKS = 8;
    private static final int DYING_TIME = 4;

    @Test
    void update_should_drop_a_selected_unit_that_dies() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();

        skirmish.runTicks(TICKS);

        GameView view = skirmish.getView();
        Player local = view.getLocalPlayer();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        StandardScreenSelection selection = new StandardScreenSelection(view, camera, new PointerCapture());
        Unit unit = null;

        for (Unit candidate : view.getUnits()) {
            if (candidate.getOwner() == local) {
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
}

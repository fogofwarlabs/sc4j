package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tests the draw order of the units: the units and the dying units of a game view, in increasing depth of their positions.
 */
final class UnitDrawOrderTest {
    private static final int DYING_TIME = 4;

    @Test
    void sort_should_order_the_units_and_the_dying_units_by_depth() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        WorldProjection projection = new SquareProjection();
        UnitDrawOrder order = new UnitDrawOrder();
        Unit dying = view.getUnits().getFirst();

        skirmish.getSession().getGame().getUnitLifecycle().remove(dying, RemovalCause.DEATH, DYING_TIME);

        Set<Unit> expected = new HashSet<>(view.getUnits());

        expected.add(dying);

        List<Unit> sorted = order.sort(view, projection);

        Assertions.assertEquals(expected, Set.copyOf(sorted));
        Assertions.assertEquals(expected.size(), sorted.size(), "every unit is drawn once");

        for (int index = 1; index < sorted.size(); index++) {
            Unit previous = sorted.get(index - 1);
            Unit current = sorted.get(index);

            Assertions.assertTrue(projection.getDepth(previous.getPositionX(), previous.getPositionY()) <=
                                  projection.getDepth(current.getPositionX(), current.getPositionY()));
        }
    }
}

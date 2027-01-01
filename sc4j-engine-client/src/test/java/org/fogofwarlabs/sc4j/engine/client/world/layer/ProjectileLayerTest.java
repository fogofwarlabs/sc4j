package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.ProjectileView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas.Drawing;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas.Kind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that {@link ProjectileLayer} draws one dot on the position of each projectile in flight the local player sees, in the projectile colour of
 * its theme.
 */
final class ProjectileLayerTest {
    private static final int SOURCE_X = 96;
    private static final int SOURCE_Y = 96;
    private static final int TARGET_X = 320;
    private static final int TARGET_Y = 96;

    /**
     * The largest distance of a dot's edge from its projectile at zoom {@code 1}.
     */
    private static final int DOT_REACH = 4;

    private static final int FOGGED_SOURCE_X = 448;
    private static final int FOGGED_SOURCE_Y = 448;
    private static final int FOGGED_TARGET_X = 448;
    private static final int FOGGED_TARGET_Y = 320;

    private static final int THEME_PROJECTILE_COLOR = 0x20406080;

    @Test
    void the_layer_draws_a_dot_on_each_projectile() {
        ShapeWorldScenario world = new ShapeWorldScenario();
        SkirmishScenario scenario = world.getScenario();
        GameView view = world.getView();
        RecordingCanvas canvas = world.getCanvas();
        ProjectileLayer layer = new ProjectileLayer(canvas, view);
        int color = Theme.EMPTY.getColor(WorldStyles.PROJECTILE_COLOR);
        Unit source = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, scenario.getSpearman(), SOURCE_X, SOURCE_Y);
        Unit target = world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, scenario.getSpearman(), TARGET_X, TARGET_Y);

        layer.draw(world.getViewport());

        Assertions.assertEquals(List.of(), canvas.getDrawings(), "a world without projectiles");
        Assertions.assertNotNull(world.getGame().getSystem(ProjectileSystem.KEY).launch(world.getDart(), source, target));

        layer.draw(world.getViewport());

        ProjectileView projectile = view.getProjectiles().getFirst();
        int x = projectile.getX();
        int y = projectile.getY();
        List<Drawing> dots = canvas.findDrawings(Kind.FILL, color);

        Assertions.assertEquals(1, dots.size());
        Assertions.assertTrue(dots.getFirst().isInside(x - DOT_REACH, y - DOT_REACH, x + DOT_REACH, y + DOT_REACH), "the dot around the projectile");
        Assertions.assertTrue(dots.getFirst().getLeft() < x && dots.getFirst().getTop() < y, "the dot around the projectile");
    }

    @Test
    void the_layer_draws_no_dot_on_a_projectile_the_local_player_does_not_see() {
        ShapeWorldScenario world = new ShapeWorldScenario(true);
        SkirmishScenario scenario = world.getScenario();
        GameView view = world.getView();
        Player local = view.findLocalPlayer();
        RecordingCanvas canvas = world.getCanvas();
        Unit lookout = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, scenario.getSpearman(), SOURCE_X, SOURCE_Y);
        Unit source = world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, scenario.getSpearman(), FOGGED_SOURCE_X, FOGGED_SOURCE_Y);
        Unit target = world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, scenario.getSpearman(), FOGGED_TARGET_X, FOGGED_TARGET_Y);

        world.updateSight(lookout);

        Assertions.assertNotNull(local);
        Assertions.assertNotNull(world.getGame().getSystem(ProjectileSystem.KEY).launch(world.getDart(), source, target));

        ProjectileView projectile = view.getProjectiles().getFirst();

        Assertions.assertTrue(view.isVisible(local, SOURCE_X, SOURCE_Y), "the local player sees around its own unit");
        Assertions.assertFalse(view.isVisible(local, projectile.getX(), projectile.getY()), "the projectile lies in the fog");

        new ProjectileLayer(canvas, view).draw(world.getViewport());

        Assertions.assertEquals(List.of(), canvas.getDrawings());
    }

    @Test
    void the_layer_takes_the_projectile_color_of_its_theme() {
        ShapeWorldScenario world = new ShapeWorldScenario();
        SkirmishScenario scenario = world.getScenario();
        RecordingCanvas canvas = world.getCanvas();
        ProjectileLayer layer = new ProjectileLayer(canvas, world.getView());
        Unit source = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, scenario.getSpearman(), SOURCE_X, SOURCE_Y);
        Unit target = world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, scenario.getSpearman(), TARGET_X, TARGET_Y);

        Assertions.assertNotNull(world.getGame().getSystem(ProjectileSystem.KEY).launch(world.getDart(), source, target));

        layer.setTheme(new Theme.Builder().set(WorldStyles.PROJECTILE_COLOR, THEME_PROJECTILE_COLOR).build());
        layer.draw(world.getViewport());

        Assertions.assertEquals(1, canvas.findDrawings(Kind.FILL, THEME_PROJECTILE_COLOR).size());
        Assertions.assertEquals(List.of(), canvas.findDrawings(Kind.FILL, Theme.EMPTY.getColor(WorldStyles.PROJECTILE_COLOR)));
    }
}

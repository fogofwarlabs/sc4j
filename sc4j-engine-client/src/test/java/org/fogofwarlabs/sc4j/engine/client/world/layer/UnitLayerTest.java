package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSelector;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas.Drawing;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas.Kind;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprites;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.fogofwarlabs.sc4j.engine.visibility.Sighting;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that {@link UnitLayer} draws structures as their footprints, air units as diamonds and other units as circles in team colours and units that
 * hold resources in the resource colour of its theme, also as the shapes of {@link UnitSpriteLayer} for units without sprite. Also tests that both
 * layers draw the sightings of the viewed player's memory whose units it no longer sees.
 */
final class UnitLayerTest {
    private static final int KEEP_X = 96;
    private static final int KEEP_Y = 96;
    private static final int SPEARMAN_X = 256;
    private static final int SPEARMAN_Y = 96;
    private static final int FLYER_X = 384;
    private static final int FLYER_Y = 96;
    private static final int MINE_X = 96;
    private static final int MINE_Y = 320;
    private static final int LOOKOUT_X = 192;
    private static final int LOOKOUT_Y = 320;

    private static final int CIRCLE_STRIPS = 8;

    private static final int THEME_RESOURCE_COLOR = 0x20406080;

    /**
     * A provider without resources, for sprites of no visual type.
     */
    private static final @NotNull ResourceProvider NO_RESOURCES = new ResourceProvider() {
        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            throw ResourceNotFoundException.create(type, key);
        }
    };

    private static @NotNull List<@NotNull Drawing> findFills(@NotNull RecordingCanvas canvas, int teamColor, @NotNull UnitView unitView) {
        return findFills(canvas, teamColor, unitView.getLeft(), unitView.getTop(), unitView.getRight() + 1, unitView.getBottom() + 1);
    }

    private static @NotNull List<@NotNull Drawing> findFills(@NotNull RecordingCanvas canvas, int teamColor, @NotNull Sighting sighting) {
        return findFills(canvas, teamColor, sighting.getLeft(), sighting.getTop(), sighting.getRight() + 1, sighting.getBottom() + 1);
    }

    private static @NotNull List<@NotNull Drawing> findFills(@NotNull RecordingCanvas canvas, int teamColor,
                                                             int left, int top, int right, int bottom) {
        List<Drawing> found = new ArrayList<>();

        for (Drawing drawing : canvas.getDrawings()) {
            if (drawing.getKind() == Kind.FILL && drawing.getColor() >>> Byte.SIZE == teamColor && drawing.isInside(left, top, right, bottom)) {
                found.add(drawing);
            }
        }

        return found;
    }

    private static void assertFillsBox(@NotNull List<@NotNull Drawing> fills, boolean rectangle, @NotNull UnitView unitView) {
        Assertions.assertEquals(1, fills.size());
        Assertions.assertEquals(rectangle, fills.getFirst().isRectangle());
        Assertions.assertTrue(fills.getFirst().hasBox(unitView.getLeft(), unitView.getTop(), unitView.getRight() + 1, unitView.getBottom() + 1));
    }

    private static void assertFillsBox(@NotNull List<@NotNull Drawing> fills, boolean rectangle, @NotNull Sighting sighting) {
        Assertions.assertEquals(1, fills.size(), "the sighting is drawn once");
        Assertions.assertEquals(rectangle, fills.getFirst().isRectangle());
        Assertions.assertTrue(fills.getFirst().hasBox(sighting.getLeft(), sighting.getTop(), sighting.getRight() + 1, sighting.getBottom() + 1));
    }

    @Test
    void the_layer_draws_each_unit_as_the_shape_of_its_kind() {
        ShapeWorldScenario world = new ShapeWorldScenario();
        SkirmishScenario scenario = world.getScenario();
        GameView view = world.getView();
        UnitView keep = view.getUnitView(world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, scenario.getKeep(), KEEP_X, KEEP_Y));
        UnitView spearman = view.getUnitView(world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, scenario.getSpearman(), SPEARMAN_X, SPEARMAN_Y));
        UnitView flyer = view.getUnitView(world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getFlyer(), FLYER_X, FLYER_Y));
        UnitView mine = view.getUnitView(world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, scenario.getGoldMine(), MINE_X, MINE_Y));
        RecordingCanvas canvas = world.getCanvas();
        int teamColor = view.getPlayerView(world.getGame().getPlayer(ShapeWorldScenario.OWNER_SLOT)).getColor();
        int resourceColor = Theme.EMPTY.getColor(WorldStyles.RESOURCE_COLOR) >>> Byte.SIZE;

        new UnitLayer(canvas, view).draw(world.getViewport());

        List<Drawing> strips = findFills(canvas, teamColor, spearman);

        assertFillsBox(findFills(canvas, teamColor, keep), true, keep);
        assertFillsBox(findFills(canvas, teamColor, flyer), false, flyer);
        assertFillsBox(findFills(canvas, resourceColor, mine), true, mine);

        Assertions.assertEquals(CIRCLE_STRIPS, strips.size());
        Assertions.assertTrue(strips.stream().noneMatch(Drawing::isRectangle), "the strips of a circle");
    }

    @Test
    void the_layers_take_the_resource_color_of_their_theme() throws IOException {
        ShapeWorldScenario world = new ShapeWorldScenario();
        GameView view = world.getView();
        UnitView mine = view.getUnitView(world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, world.getScenario().getGoldMine(), MINE_X, MINE_Y));
        RecordingCanvas canvas = world.getCanvas();
        Theme theme = new Theme.Builder().set(WorldStyles.RESOURCE_COLOR, THEME_RESOURCE_COLOR).build();
        UnitLayer layer = new UnitLayer(canvas, view);

        layer.setTheme(theme);
        layer.draw(world.getViewport());

        assertFillsBox(findFills(canvas, THEME_RESOURCE_COLOR >>> Byte.SIZE, mine), true, mine);

        canvas.clear();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             VisualSprites sprites = VisualSprites.open(NO_RESOURCES, world.getGame().getContentDefinition(), residency.getPool(),
                                                        MaterialSelector.STANDARD);
             UnitSpriteLayer spriteLayer = new UnitSpriteLayer(canvas, view, sprites)) {
            spriteLayer.setTheme(theme);
            spriteLayer.draw(world.getViewport());
        }

        assertFillsBox(findFills(canvas, THEME_RESOURCE_COLOR >>> Byte.SIZE, mine), true, mine);
    }

    @Test
    void the_layers_draw_the_sighting_of_a_structure_the_viewed_player_no_longer_sees() throws IOException {
        ShapeWorldScenario world = new ShapeWorldScenario(true);
        Game game = world.getGame();
        GameView view = world.getView();
        Unit lookout = world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, world.getScenario().getSpearman(), LOOKOUT_X, LOOKOUT_Y);
        Unit mine = world.spawnUnit(ShapeWorldScenario.NEUTRAL_SLOT, world.getScenario().getGoldMine(), MINE_X, MINE_Y);
        SightingMemory memory = new SightingMemory.Builder().build(game, game.getPlayer(ShapeWorldScenario.OWNER_SLOT));
        RecordingCanvas canvas = world.getCanvas();
        UnitLayer layer = new UnitLayer(canvas, view);
        int resourceColor = Theme.EMPTY.getColor(WorldStyles.RESOURCE_COLOR) >>> Byte.SIZE;

        world.updateSight(lookout);
        memory.update(game.getSystem(VisibilitySystem.KEY));

        Sighting sighting = memory.findSighting(mine);

        Assertions.assertNotNull(sighting, "the memory holds the structure in sight");

        layer.setSightingMemory(memory);
        layer.draw(world.getViewport());

        Assertions.assertEquals(1, findFills(canvas, resourceColor, sighting).size(), "a structure in sight is drawn once, as the unit");

        game.getUnitLifecycle().remove(mine, RemovalCause.REMOVED, 0);
        canvas.clear();
        layer.draw(world.getViewport());

        assertFillsBox(findFills(canvas, resourceColor, sighting), true, sighting);

        canvas.clear();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             VisualSprites sprites = VisualSprites.open(NO_RESOURCES, game.getContentDefinition(), residency.getPool(), MaterialSelector.STANDARD);
             UnitSpriteLayer spriteLayer = new UnitSpriteLayer(canvas, view, sprites)) {
            spriteLayer.setSightingMemory(memory);
            spriteLayer.draw(world.getViewport());
        }

        assertFillsBox(findFills(canvas, resourceColor, sighting), true, sighting);

        view.setViewedPlayer(game.getPlayer(ShapeWorldScenario.NEUTRAL_SLOT));
        canvas.clear();
        layer.draw(world.getViewport());

        Assertions.assertTrue(findFills(canvas, resourceColor, sighting).isEmpty(), "only the memory of the viewed player is drawn");
    }
}

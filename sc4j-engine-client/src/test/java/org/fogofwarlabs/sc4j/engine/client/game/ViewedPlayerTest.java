package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.StandardSelectionRules;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.hud.ResourceDisplay;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.visibility.Sighting;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Tests that the game screen shows the sight of the view's viewed player apart from the local player, and keeps the viewed player's memory of
 * the units it saw and sets it on the world view's layers.
 */
final class ViewedPlayerTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int LINE_HEIGHT = 6;
    private static final int TICKS = 4;
    private static final long UPDATE_MILLISECONDS = 16;

    private static final int RAIDER_SLOT = 1;
    private static final int HIDDEN_X = 896;
    private static final int HIDDEN_Y = 1088;
    private static final int LOOKOUT_DISTANCE = 128;
    private static final int PICK_OFFSET = 4;

    /**
     * Measures nothing and draws nothing.
     */
    private static final class EmptyFont implements Font {
        /**
         * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
         */
        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
        }

        /**
         * @return the style of the forms without one: the font's own colour codes and kerning at one canvas unit per font unit
         */
        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }


        /**
         * Measures how far the pen moves over a line in a style.
         *
         * @param text  the line, without line breaks
         * @param style the style: its colour codes do not advance, its kerning and scale apply
         * @return the advance of the line in canvas units
         */
        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return 0;
        }

        /**
         * Draws a line in a style. The pen starts at {@code x} and moves by each advance times the style's scale, in canvas units.
         *
         * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
         * @param text   the line, without line breaks
         * @param x      the left edge of the pen in canvas units
         * @param y      the line top in canvas units
         * @param color  the packed {@code 0xRRGGBBAA} colour the line starts in
         * @param style  the style of the line
         * @return the pen position after the line
         */
        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            return x;
        }
    }

    /**
     * A unit layer that draws nothing and holds the sighting memory set on it.
     */
    private static final class MemoryLayer implements WorldLayer {
        private @Nullable SightingMemory memory;

        @Override
        public void setSightingMemory(@Nullable SightingMemory memory) {
            this.memory = memory;
        }

        @Override
        public void draw(@NotNull ViewTransform viewport) {
        }
    }

    private static @NotNull GameScreen createScreen(@NotNull SkirmishSessionScenario skirmish, SightingMemory.@NotNull Builder memory,
                                                    @NotNull WorldLayer unitLayer) {
        return new GameScreen.Builder(skirmish.getSession(), skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT), new UiLayerStack(), new EmptyFont(),
                                      new SquareProjection(), type -> type.getId().getName(), Locale.ENGLISH)
                .setUnitLayer(unitLayer)
                .setSightingMemory(memory)
                .build();
    }

    private static @NotNull Unit spawn(@NotNull Game game, @NotNull Player owner, @NotNull SkirmishScenario content, boolean building, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, owner, building ? content.getBarracks() : content.getScout(), x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    @Test
    void selection_rules_and_resource_display_follow_the_viewed_player_while_the_local_player_stays() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Game game = session.getGame();
        Player local = view.getLocalPlayer();
        Player raider = game.getPlayer(RAIDER_SLOT);
        Unit barracks = spawn(game, raider, skirmish.getScenario(), true, HIDDEN_X, HIDDEN_Y);
        StandardSelectionRules rules = new StandardSelectionRules(view);

        skirmish.runTicks(TICKS);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, view, new ImageCanvas(WIDTH, HEIGHT), new UiLayerStack(),
                                                                      new EmptyFont())) {
            ResourceDisplay resources = screen.getHud().getResourceDisplay();

            Assertions.assertNotNull(local);
            Assertions.assertNotNull(resources);

            screen.setPlayerNames(player -> "Player " + player.getIndex());
            screen.update(UPDATE_MILLISECONDS);

            Assertions.assertSame(local, view.findViewedPlayer(), "the view starts with the local player's sight");
            Assertions.assertFalse(rules.isListable(barracks), "a unit out of the local player's sight is not listed");
            Assertions.assertSame(local, resources.getViewedPlayer());

            view.setViewedPlayer(raider);
            screen.update(UPDATE_MILLISECONDS);

            Assertions.assertSame(local, view.getLocalPlayer(), "the local player stays");
            Assertions.assertTrue(rules.isListable(barracks), "the viewed player's sight lists its own unit");
            Assertions.assertSame(raider, resources.getViewedPlayer(), "the resource display follows the viewed player");

            view.setViewedPlayer(null);
            screen.update(UPDATE_MILLISECONDS);

            Assertions.assertTrue(rules.isListable(barracks), "without viewed player every unit is seen");
            Assertions.assertNull(resources.getViewedPlayer());
        }
    }

    @Test
    void the_fog_and_the_minimap_fog_follow_the_viewed_player_in_their_textures_until_the_screen_closes() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        GridTopology tiles = view.getTerrain().getTileGrid();
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);
        UiSurface surface = UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE);
        List<Texture> fogTextures;

        skirmish.runTicks(TICKS);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, view, canvas, new UiLayerStack(), new EmptyFont())) {
            screen.draw(surface);

            fogTextures = canvas.getUploadedTextures().stream()
                                .filter(texture -> texture.getWidth() == tiles.getColumnCount() && texture.getHeight() == tiles.getRowCount())
                                .toList();

            Assertions.assertEquals(2, fogTextures.size(), "the world fog and the minimap fog, one texel a tile each");

            int uploaded = canvas.getUploadedTextures().size();

            view.setViewedPlayer(session.getGame().getPlayer(RAIDER_SLOT));
            screen.update(UPDATE_MILLISECONDS);
            screen.draw(surface);

            Assertions.assertEquals(uploaded, canvas.getUploadedTextures().size(), "the new sight is written into the same textures");
            Assertions.assertTrue(fogTextures.stream().noneMatch(canvas.getReleasedTextures()::contains));
        }

        Assertions.assertTrue(canvas.getReleasedTextures().containsAll(fogTextures), "closing the screen releases both fog textures");
    }

    @Test
    void sighting_memory_follows_the_viewed_player_and_targets_the_seen_position_of_a_remembered_unit() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Game game = session.getGame();
        Player local = view.getLocalPlayer();
        Player raider = game.getPlayer(RAIDER_SLOT);

        Assertions.assertNotNull(local);

        Unit barracks = spawn(game, raider, skirmish.getScenario(), true, HIDDEN_X, HIDDEN_Y);
        Unit lookout = spawn(game, local, skirmish.getScenario(), false, barracks.getPositionX(), barracks.getPositionY() - LOOKOUT_DISTANCE);
        int seenX = barracks.getPositionX();
        int seenY = barracks.getPositionY();

        MemoryLayer unitLayer = new MemoryLayer();

        try (GameScreen screen = createScreen(skirmish, new SightingMemory.Builder(), unitLayer)) {
            skirmish.runTicks(TICKS);

            SightingMemory memory = screen.findSightingMemory();

            Assertions.assertNotNull(memory);
            Assertions.assertSame(local, memory.getPlayer(), "the screen keeps the memory of the viewed player");
            Assertions.assertSame(memory, unitLayer.memory, "the world view's layers draw the memory");
            Assertions.assertNotNull(memory.findSighting(barracks), "the memory holds the structure in sight");

            game.getUnitLifecycle().remove(lookout, RemovalCause.REMOVED, 0);
            skirmish.runTicks(TICKS);

            Assertions.assertFalse(view.isUnitVisible(local, barracks));

            Sighting sighting = memory.findSighting(barracks);
            Camera camera = screen.getCamera();

            Assertions.assertNotNull(sighting, "the memory keeps the structure out of sight");

            screen.layOut(WIDTH, HEIGHT);
            camera.centerOn(seenX, seenY);

            ViewTransform transform = camera.getTransform();
            CommandTarget target = screen.pick(transform.toScreenX(seenX + PICK_OFFSET), transform.toScreenY(seenY + PICK_OFFSET));

            Assertions.assertNotNull(target);
            Assertions.assertNull(target.getUnit(), "a command on the remembered structure does not target the hidden unit");
            Assertions.assertEquals(seenX, target.getX(), "the target is the seen position");
            Assertions.assertEquals(seenY, target.getY());

            view.setViewedPlayer(raider);
            screen.update(UPDATE_MILLISECONDS);

            SightingMemory followed = screen.findSightingMemory();

            Assertions.assertNotNull(followed);
            Assertions.assertSame(raider, followed.getPlayer(), "a new viewed player starts a memory of its own");
            Assertions.assertNull(followed.findSighting(barracks), "the viewed player's own structure is not remembered");
            Assertions.assertSame(followed, unitLayer.memory, "the layers draw the memory of the new viewed player");

            view.setViewedPlayer(null);
            screen.update(UPDATE_MILLISECONDS);

            Assertions.assertNull(screen.findSightingMemory(), "a view of everything keeps no memory");
            Assertions.assertNull(unitLayer.memory);
        }
    }

    @Test
    void a_restore_brings_back_the_sighting_memory_of_the_restored_tick_or_starts_it_again() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Simulation simulation = session.getSimulation();
        Game game = session.getGame();
        Player local = skirmish.getView().getLocalPlayer();
        Player raider = game.getPlayer(RAIDER_SLOT);
        Unit barracks = spawn(game, raider, skirmish.getScenario(), true, HIDDEN_X, HIDDEN_Y);
        StateSnapshotBuffer unseen = new StateSnapshotBuffer();
        StateSnapshotBuffer remembered = new StateSnapshotBuffer();

        Assertions.assertNotNull(local);

        skirmish.runTicks(TICKS);
        unseen.capture(game, false);

        try (GameScreen screen = createScreen(skirmish, new SightingMemory.Builder(), new MemoryLayer())) {
            Unit lookout = spawn(game, local, skirmish.getScenario(), false, barracks.getPositionX(), barracks.getPositionY() - LOOKOUT_DISTANCE);

            skirmish.runTicks(TICKS);
            game.getUnitLifecycle().remove(lookout, RemovalCause.REMOVED, 0);
            skirmish.runTicks(TICKS);
            remembered.capture(game, false);

            SightingMemory memory = screen.findSightingMemory();

            Assertions.assertNotNull(memory);
            Assertions.assertNotNull(memory.findSighting(barracks), "the memory keeps the structure out of sight");

            simulation.restore(unseen, false);

            Assertions.assertSame(memory, screen.findSightingMemory());
            Assertions.assertNull(memory.findSighting(barracks), "a snapshot without the memory starts it again from the restored sight");

            simulation.restore(remembered, false);

            Assertions.assertNotNull(memory.findSighting(barracks), "the snapshot brings the sighting of the restored tick back");

            simulation.restore(unseen, false);
            skirmish.getView().setViewedPlayer(raider);
            screen.update(UPDATE_MILLISECONDS);
            simulation.restore(remembered, false);

            SightingMemory followed = screen.findSightingMemory();

            Assertions.assertNotNull(followed);
            Assertions.assertSame(raider, followed.getPlayer(), "the memory of another viewed player is skipped, not read into the followed one");
        }
    }
}

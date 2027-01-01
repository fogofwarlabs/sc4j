package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.animation.ClipTimeline;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.SpriteDrawer;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.UnitDrawOrder;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprite;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprites;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.visibility.Sighting;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Engine default unit {@link WorldLayer} with sprites: draws the units and dying units the viewed player sees as frames of their visuals'
 * {@link VisualSprite}s, in depth order ({@link UnitDrawOrder}), through a {@link SpriteDrawer} of the default stages, so that every shadow lies
 * under every unit. The sprite is the one of the clip the unit plays ({@link VisualSprites#findSprite(VisualType, AnimationKind)}), the frame
 * follows the unit's visual frame and its heading turned to the screen ({@link #selectFrame}); the sheet's anchor is placed on the unit's
 * projected position, scaled with the zoom, and the frame is drawn with the sprite's material in the owner's team colour. A unit without visual
 * shows the standing frame of its type. A unit whose sprite is missing, not resident yet or has an indexed colour layer is drawn as its shape
 * ({@link UnitLayer}). Without a viewed player every unit is drawn.
 * <p>
 * With the sighting memory of the viewed player ({@link #setSightingMemory}) the layer first draws, under the units, each sighting whose unit
 * left the game or the player does not see, in depth order: the frame of the sprite of the clip the unit played when seen
 * ({@link #selectSightingFrame}) at the seen position, in the owner's team colour, or the shape of the unit's type when seen. The fog layer over
 * the units dims them.
 * <p>
 * A sheet with detail sheets ({@link VisualSprite#getSheets}) is drawn from the detail of the canvas's pixel scale times the zoom; a sheet without
 * details is scaled.
 * <p>
 * As a {@link PlacementGhost} it draws the standing frame of a building type's visual in the team colour of the local player, or of the first
 * player without one.
 * <p>
 * A game picks the shown frame itself, such as by distance or progress over a {@link ClipTimeline}, by overriding {@link #selectFrame} and
 * {@link #selectSightingFrame}.
 */
public class UnitSpriteLayer implements WorldLayer, PlacementGhost, AutoCloseable {
    private static final int TEAM_COLOR_SHIFT = 8;
    private static final int OPAQUE_ALPHA = 0xFF;

    private static int toTeamColor(int playerColor) {
        return playerColor << TEAM_COLOR_SHIFT | OPAQUE_ALPHA;
    }

    private static int fadeShadow(int shadowColor, int ghostColor) {
        int alpha = (shadowColor & OPAQUE_ALPHA) * (ghostColor & OPAQUE_ALPHA) / OPAQUE_ALPHA;

        return shadowColor & ~OPAQUE_ALPHA | alpha;
    }


    private final @NotNull GameView view;
    private final @NotNull VisualSprites sprites;

    private final @NotNull UnitDrawOrder order;
    private final @NotNull UnitLayer shapes;

    private final @NotNull SpriteDrawer drawer;
    private final @NotNull SpriteDraw draw;

    private @Nullable SightingMemory sightingMemory;

    /**
     * Creates a {@link UnitSpriteLayer} instance; it uploads nothing until it draws.
     *
     * @param canvas  the canvas the layer draws on
     * @param view    the game view
     * @param sprites the sprites of the visual types
     */
    public UnitSpriteLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull VisualSprites sprites) {
        this.view    = view;
        this.sprites = sprites;

        this.order  = new UnitDrawOrder();
        this.shapes = new UnitLayer(canvas, view);

        this.drawer = new SpriteDrawer(canvas);
        this.draw   = new SpriteDraw();

        this.sightingMemory = null;
    }

    /**
     * Sets the theme the shapes of the units without sprite take their colours from ({@link UnitLayer#setTheme}).
     *
     * @param theme the theme
     */
    @Override
    public void setTheme(@NotNull Theme theme) {
        this.shapes.setTheme(theme);
    }

    /**
     * Sets the memory whose sightings the layer draws while it is the memory of the viewed player.
     *
     * @param memory the memory, or {@code null} for none
     */
    @Override
    public void setSightingMemory(@Nullable SightingMemory memory) {
        this.sightingMemory = memory;
    }


    /**
     * Draws the layer for a frame: the picture of each sighting of the viewed player whose unit left the game or the player does not see, then
     * the picture of every shown unit and dying unit the viewed player sees, both in depth order.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        Player player = this.view.findViewedPlayer();
        SightingMemory memory = this.sightingMemory;
        WorldProjection projection = viewport.getProjection();

        this.drawer.attach(this.sprites.getPool());

        if (memory != null && player != null && memory.getPlayer() == player) {
            this.drawSightings(viewport, memory, player);
        }

        List<Unit> units = this.order.sort(this.view, projection);

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = this.view.getUnitView(unit);
            Player owner = unitView.findOwner();
            UnitType type = unitView.findType();

            if (owner == null || type == null || !unitView.isPlaced() || player != null && !this.view.isUnitVisible(player, unit)) {
                continue;
            }

            VisualType visual = unitView.findVisualType();
            VisualSprite sprite = visual != null ? this.sprites.findSprite(visual, unitView.findAnimationKind()) : this.sprites.findUnitSprite(type);
            int playerColor = this.view.getPlayerView(owner).getColor();

            if (sprite == null) {
                this.shapes.drawShape(viewport, unitView, playerColor);

                continue;
            }

            int frameIndex = visual != null ? this.selectFrame(unitView, sprite, projection) : sprite.selectStandingFrame();

            if (!this.drawSprite(viewport, sprite, frameIndex, unitView.getX(), unitView.getY(), playerColor)) {
                this.shapes.drawShape(viewport, unitView, playerColor);
            }
        }

        this.drawer.flushStages();
    }

    /**
     * Selects the frame of its sprite a unit with a visual shows.
     *
     * @param unitView   the view of the unit
     * @param sprite     the sprite of the clip the unit plays
     * @param projection the projection of the frame's viewport
     * @return the frame index in the sprite's sheet
     * @implSpec Returns the unit's visual frame in the facing row of its heading turned to the screen ({@link VisualSprite#selectFrame}).
     */
    public int selectFrame(@NotNull UnitView unitView, @NotNull VisualSprite sprite, @NotNull WorldProjection projection) {
        return sprite.selectFrame(unitView.getVisualFrame(), projection.toScreenDirection(unitView.getHeading()));
    }

    /**
     * Selects the frame of its sprite a sighting with a visual shows.
     *
     * @param sighting   the sighting
     * @param sprite     the sprite of the clip the unit played when seen
     * @param projection the projection of the frame's viewport
     * @return the frame index in the sprite's sheet
     * @implSpec Returns the visual frame when seen in the facing row of the heading when seen turned to the screen
     *         ({@link VisualSprite#selectFrame}).
     */
    public int selectSightingFrame(@NotNull Sighting sighting, @NotNull VisualSprite sprite, @NotNull WorldProjection projection) {
        return sprite.selectFrame(sighting.getVisualFrame(), projection.toScreenDirection(sighting.getHeading()));
    }

    /**
     * Draws the ghost of a building type at a world position.
     * <p>
     * Draws the standing frame of the type's visual anchored at the position, multiplied by the colour, with its shadow faded by the colour's
     * alpha; a type without a drawable sprite draws nothing.
     *
     * @param viewport the frame's viewport
     * @param type     the building type
     * @param x        the world x of the building's position, the center of its footprint
     * @param y        the world y of the building's position, the center of its footprint
     * @param color    the packed {@code 0xRRGGBBAA} colour the picture is multiplied by, its alpha the ghost's opacity
     */
    @Override
    public void drawGhost(@NotNull ViewTransform viewport, @NotNull UnitType type, int x, int y, int color) {
        VisualSprite sprite = this.sprites.findUnitSprite(type);

        if (sprite == null) {
            return;
        }

        Player owner = this.view.findLocalPlayer();
        List<Player> players = this.view.getPlayers();

        if (owner == null && !players.isEmpty()) {
            owner = players.getFirst();
        }

        this.draw.reset();
        this.draw.setTint(color);
        this.draw.setTeamColor(owner != null ? toTeamColor(this.view.getPlayerView(owner).getColor()) : SpriteDraw.NO_TEAM_COLOR);
        this.draw.setShadow(fadeShadow(SpriteDraw.DEFAULT_SHADOW_COLOR, color), 0, 0);
        this.drawer.attach(this.sprites.getPool());
        this.drawer.draw(sprite.getSheets(), sprite.selectStandingFrame(), sprite.getMaterial(), x, y, viewport, this.draw);
        this.drawer.flushStages();
    }

    /**
     * Draws each sighting of a memory whose unit left the game or the player does not see, in depth order: the frame of its sprite, or the shape
     * of its type.
     */
    private void drawSightings(@NotNull ViewTransform viewport, @NotNull SightingMemory memory, @NotNull Player player) {
        WorldProjection projection = viewport.getProjection();
        List<Sighting> sightings = this.order.sort(memory, projection);

        for (int index = 0; index < sightings.size(); index++) {
            Sighting sighting = sightings.get(index);
            Player owner = sighting.findOwner();

            if (owner == null || !UnitLayer.isSightingDrawn(this.view, player, sighting)) {
                continue;
            }

            VisualType visual = sighting.findVisualType();
            VisualSprite sprite = visual != null ? this.sprites.findSprite(visual, sighting.findAnimationKind())
                                                 : this.sprites.findUnitSprite(sighting.getType());
            int playerColor = this.view.getPlayerView(owner).getColor();

            if (sprite == null) {
                this.shapes.drawShape(viewport, sighting, playerColor);

                continue;
            }

            int frameIndex = visual != null ? this.selectSightingFrame(sighting, sprite, projection) : sprite.selectStandingFrame();

            if (!this.drawSprite(viewport, sprite, frameIndex, sighting.getX(), sighting.getY(), playerColor)) {
                this.shapes.drawShape(viewport, sighting, playerColor);
            }
        }
    }

    /**
     * Draws a frame of a sprite anchored at a world position in a player's team colour.
     *
     * @return {@code true} if the frame was drawn, {@code false} if its sheet is not resident or cannot be drawn
     */
    private boolean drawSprite(@NotNull ViewTransform viewport, @NotNull VisualSprite sprite, int frameIndex, int x, int y, int playerColor) {
        this.draw.reset();
        this.draw.setTeamColor(toTeamColor(playerColor));

        return this.drawer.draw(sprite.getSheets(), frameIndex, sprite.getMaterial(), x, y, viewport, this.draw);
    }

    /**
     * Disposes resources: the sheets' textures belong to the sprites ({@link VisualSprites#close}), which the layer does not own.
     */
    @Override
    public void close() {
        this.draw.reset();
    }
}

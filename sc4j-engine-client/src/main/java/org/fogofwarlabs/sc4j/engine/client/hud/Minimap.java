package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainColors;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shows the whole map in a HUD rectangle: the engine default {@link MinimapDisplay}. Positions are positions of its layer. The map's bounds on the
 * projected plane of the camera's {@link WorldProjection} fill the rectangle at their own aspect, centered: the map area ({@link #getMapAreaLeft}).
 * <p>
 * The plain {@link #SKIN} draws the theme's {@link HudStyles#MINIMAP_BACKGROUND}, the terrain of {@link TerrainColors}, the local player's fog by
 * tile, the units the player sees as dots, the pings, the camera's shown area ({@link Camera#getShownX}) as an outline and the theme's
 * {@link HudStyles#MINIMAP_BORDER}. The colours and the ping size come from the theme's {@link MinimapStyle} ({@link HudStyles#MINIMAP}).
 * <p>
 * A left press moves the camera's center to the pointed place and begins a drag in the client's {@link PointerCapture} that follows the pointer
 * until the left release. Pings ({@link #addPing}) last a number of frames of a frame interval each ({@link #update}), at most a number of pings
 * at once.
 */
public final class Minimap extends Widget implements MinimapDisplay, AutoCloseable {
    /**
     * The skin of the minimap: what it draws in its map area (terrain, fog, units, pings, camera outline).
     */
    public static final @NotNull StyleKey<WidgetSkin<Minimap>> SKIN = StyleKey.of("hud-minimap-skin", Minimap::drawPlain);
    /**
     * The default number of pings shown at once; a further ping is dropped.
     */
    public static final int DEFAULT_PING_SLOTS = 8;
    /**
     * The default number of frames a ping shows.
     */
    public static final int DEFAULT_PING_FRAMES = 16;
    /**
     * The default duration of a ping frame in milliseconds.
     */
    public static final long DEFAULT_PING_FRAME_INTERVAL = 100;

    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int OPAQUE_ALPHA = 0xFF;
    private static final int ALPHA_SHIFT = 24;
    private static final float LINE_THICKNESS = 1;
    private static final float MINIMUM_DOT_SIZE = 2;
    private static final int HALF_DIVISOR = 2;
    private static final int COORDINATES_PER_CORNER = 2;

    /**
     * Moves the camera's center to the pointer while the left button is held.
     */
    private final class CameraDrag implements PointerDrag {
        /**
         * Follows a pointer move while the drag runs: centers the camera on the map position under the pointer, at the map's edge for a
         * pointer outside the minimap.
         *
         * @param x the pointer column
         * @param y the pointer row
         */
        @Override
        public void move(float x, float y) {
            Minimap.this.centerCamera(x, y);
        }

        /**
         * Takes a button release while the drag runs: the left release ends it.
         *
         * @param event the button release
         * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
         */
        @Override
        public boolean release(@NotNull InputEvent event) {
            return event.getButton() == PointerButton.LEFT;
        }

        /**
         * Drops the drag without its release action: the camera stays where it is.
         */
        @Override
        public void cancel() {
            // The camera keeps its last position.
        }
    }

    /**
     * Draws a minimap in the engine's plain look.
     *
     * @param canvas  the canvas that draws
     * @param theme   the theme
     * @param minimap the minimap
     * @param x       the minimap's left edge on the canvas
     * @param y       the minimap's top edge on the canvas
     */
    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull Minimap minimap, float x, float y) {
        minimap.drawContent(canvas, theme, x, y);
    }


    private final @NotNull GameView view;
    private final @NotNull Camera camera;
    private final @NotNull TerrainColors colors;

    private final @NotNull PointerCapture capture;
    private final @NotNull CameraDrag drag;

    private final float @NotNull [] corners;

    private final @NotNull MinimapPings pings;
    private final long pingFrameInterval;
    private long pingTime;

    private @Nullable Texture image;
    private @Nullable Texture fogImage;

    private int imageWidth;
    private int imageHeight;
    private int @NotNull [] pixelTiles;

    private int @NotNull [] tileFog;
    private int @NotNull [] nextTileFog;

    private @NotNull MinimapStyle style;

    private float areaLeft;
    private float areaTop;
    private float areaWidth;
    private float areaHeight;

    /**
     * Creates a {@link Minimap} instance with the default pings; it uploads nothing until it draws.
     *
     * @param view    the game view
     * @param camera  the camera it shows and moves, whose projection it shows the map in
     * @param colors  the terrain colours
     * @param capture the client's pointer capture, which holds the minimap's drag
     */
    public Minimap(@NotNull GameView view, @NotNull Camera camera, @NotNull TerrainColors colors, @NotNull PointerCapture capture) {
        this(view, camera, colors, capture, DEFAULT_PING_SLOTS, DEFAULT_PING_FRAMES, DEFAULT_PING_FRAME_INTERVAL);
    }

    /**
     * Creates a {@link Minimap} instance; it uploads nothing until it draws.
     *
     * @param view              the game view
     * @param camera            the camera it shows and moves, whose projection it shows the map in
     * @param colors            the terrain colours
     * @param capture           the client's pointer capture, which holds the minimap's drag
     * @param pingSlots         the number of pings shown at once
     * @param pingFrames        the number of frames a ping shows
     * @param pingFrameInterval the duration of a ping frame in milliseconds, positive
     */
    public Minimap(@NotNull GameView view, @NotNull Camera camera, @NotNull TerrainColors colors, @NotNull PointerCapture capture,
                   int pingSlots, int pingFrames, long pingFrameInterval) {
        this.view   = view;
        this.camera = camera;
        this.colors = colors;

        this.capture = capture;
        this.drag    = new CameraDrag();

        this.corners = new float[WorldProjection.OUTLINE_LENGTH];

        this.pings             = new MinimapPings(pingSlots, pingFrames);
        this.pingFrameInterval = pingFrameInterval;
        this.pingTime          = 0;

        this.image    = null;
        this.fogImage = null;

        this.imageWidth  = 0;
        this.imageHeight = 0;
        this.pixelTiles  = new int[0];

        this.tileFog     = new int[0];
        this.nextTileFog = new int[0];

        this.style = new StandardMinimapStyle();

        this.areaLeft   = 0;
        this.areaTop    = 0;
        this.areaWidth  = 0;
        this.areaHeight = 0;
    }

    /**
     * @return the widget that shows the part in the HUD layer: the minimap itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return the width-to-height ratio of the map's bounds on the projected plane of the camera's projection, positive
     */
    @Override
    public float getMapAspect() {
        return (this.camera.getBoundsRight() - this.camera.getBoundsLeft()) / (this.camera.getBoundsBottom() - this.camera.getBoundsTop());
    }

    /**
     * @return the game view the minimap shows
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the camera whose shown area the minimap outlines and moves
     */
    public @NotNull Camera getCamera() {
        return this.camera;
    }

    /**
     * @return the left edge of the map area: the part of the rectangle the map's projected bounds fill at their own aspect
     */
    public float getMapAreaLeft() {
        this.updateMapArea();

        return this.areaLeft;
    }

    /**
     * @return the top edge of the map area
     */
    public float getMapAreaTop() {
        this.updateMapArea();

        return this.areaTop;
    }

    /**
     * @return the width of the map area
     */
    public float getMapAreaWidth() {
        this.updateMapArea();

        return this.areaWidth;
    }

    /**
     * @return the height of the map area
     */
    public float getMapAreaHeight() {
        this.updateMapArea();

        return this.areaHeight;
    }

    /**
     * @return the pings of the minimap
     */
    public @NotNull MinimapPings getPings() {
        return this.pings;
    }

    /**
     * @return {@code true} if the minimap's drag holds the pointer capture, {@code false} otherwise
     */
    public boolean isDragging() {
        return this.capture.getDrag() == this.drag;
    }

    /**
     * @return {@code true} always: every press on the minimap belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }

    /**
     * @return {@code true} always: a left press moves the camera
     */
    @Override
    public boolean isPressable() {
        return true;
    }


    /**
     * Marks a world position for a while with a ping of a kind, drawn in the kind's colour ({@link MinimapPingKind#getColor}); without a free
     * ping slot it is dropped.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @param kind   the kind of the ping, for example {@link MinimapPingKind#ALERT}
     */
    @Override
    public void addPing(int worldX, int worldY, @NotNull MinimapPingKind kind) {
        this.pings.add(worldX, worldY, kind);
    }

    /**
     * Marks a world position for a while with a ping in a player's team colour; without a free ping slot it is dropped.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @param player the player whose colour the ping shows
     */
    @Override
    public void addPing(int worldX, int worldY, @NotNull Player player) {
        this.pings.add(worldX, worldY, player);
    }

    /**
     * Lets time pass for what the minimap animates: moves the pings one frame on per ping frame interval.
     *
     * @param milliseconds the time since the last frame
     */
    @Override
    public void update(long milliseconds) {
        if (!this.pings.isAnyActive()) {
            this.pingTime = 0;

            return;
        }

        this.pingTime += Math.max(0, milliseconds);

        while (this.pingTime >= this.pingFrameInterval) {
            this.pingTime -= this.pingFrameInterval;
            this.pings.advance();
        }
    }

    /**
     * Converts a position in logical units on the layer over the minimap to a world x through the projection.
     *
     * @param pointerX the logical column on the layer
     * @param pointerY the logical row on the layer
     * @return the world x, inside the map
     */
    public int toWorldX(float pointerX, float pointerY) {
        float worldX = this.camera.getProjection().toWorldX(this.toProjectedX(pointerX), this.toProjectedY(pointerY));

        return Math.clamp((long) Math.floor(worldX), 0, this.view.getMapWidth() - 1);
    }

    /**
     * Converts a position in logical units on the layer over the minimap to a world y through the projection.
     *
     * @param pointerX the logical column on the layer
     * @param pointerY the logical row on the layer
     * @return the world y, inside the map
     */
    public int toWorldY(float pointerX, float pointerY) {
        float worldY = this.camera.getProjection().toWorldY(this.toProjectedX(pointerX), this.toProjectedY(pointerY));

        return Math.clamp((long) Math.floor(worldY), 0, this.view.getMapHeight() - 1);
    }

    /**
     * Picks the target at a position in logical units on the layer: the map position under it.
     *
     * @param x the logical column on the layer
     * @param y the logical row on the layer
     * @return the target, or {@code null} if the position lies outside the minimap
     */
    @Override
    public @Nullable CommandTarget pick(float x, float y) {
        return this.contains(x - this.getLeft(), y - this.getTop()) ? CommandTarget.at(this.toWorldX(x, y), this.toWorldY(x, y)) : null;
    }

    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }

    /**
     * Draws the plain look: terrain, fog, units, pings and the camera outline.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    private void drawContent(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        this.style = theme.get(HudStyles.MINIMAP);
        this.updateMapArea();

        int width = Math.max(1, Math.round(this.areaWidth * canvas.getPixelScale()));
        int height = Math.max(1, Math.round(this.areaHeight * canvas.getPixelScale()));
        Texture texture = this.image;

        if (texture == null || width != this.imageWidth || height != this.imageHeight) {
            this.closeImages();

            texture = canvas.uploadTexture(width, height,
                                           this.colors.createImage(this.view.getTerrain(), this.camera.getProjection(), width, height));

            this.image       = texture;
            this.imageWidth  = width;
            this.imageHeight = height;
            this.pixelTiles  = TerrainColors.findPixelTiles(this.view.getTerrain(), this.camera.getProjection(), width, height);
        }

        float scaleX = this.areaWidth / (this.camera.getBoundsRight() - this.camera.getBoundsLeft());
        float scaleY = this.areaHeight / (this.camera.getBoundsBottom() - this.camera.getBoundsTop());

        theme.get(HudStyles.MINIMAP_BACKGROUND).draw(canvas, x, y, this.getWidth(), this.getHeight());
        canvas.drawTexture(texture, this.areaLeft, this.areaTop, this.areaWidth, this.areaHeight, OPAQUE_WHITE);
        this.drawFog(canvas);
        this.drawUnits(canvas);
        this.drawPings(canvas);

        canvas.setClip((int) x, (int) y, (int) Math.ceil(this.getWidth()), (int) Math.ceil(this.getHeight()));
        canvas.drawRectangle(this.areaLeft + (this.camera.getShownX() - this.camera.getBoundsLeft()) * scaleX,
                             this.areaTop + (this.camera.getShownY() - this.camera.getBoundsTop()) * scaleY,
                             this.camera.getShownWidth() * scaleX, this.camera.getShownHeight() * scaleY,
                             LINE_THICKNESS, this.style.getCameraColor());
        canvas.setClip(0, 0, -1, -1);
        theme.get(HudStyles.MINIMAP_BORDER).draw(canvas, x, y, this.getWidth(), this.getHeight());
    }

    private float toProjectedX(float pointerX) {
        this.updateMapArea();

        return this.camera.getBoundsLeft() +
               (pointerX - this.areaLeft) * (this.camera.getBoundsRight() - this.camera.getBoundsLeft()) / this.areaWidth;
    }

    private float toProjectedY(float pointerY) {
        this.updateMapArea();

        return this.camera.getBoundsTop() +
               (pointerY - this.areaTop) * (this.camera.getBoundsBottom() - this.camera.getBoundsTop()) / this.areaHeight;
    }

    /**
     * Fits the map's projected bounds into the rectangle at their own aspect, centered: the map area.
     */
    private void updateMapArea() {
        float boundsWidth = this.camera.getBoundsRight() - this.camera.getBoundsLeft();
        float boundsHeight = this.camera.getBoundsBottom() - this.camera.getBoundsTop();
        float scale = Math.min(this.getWidth() / boundsWidth, this.getHeight() / boundsHeight);

        this.areaWidth  = boundsWidth * scale;
        this.areaHeight = boundsHeight * scale;
        this.areaLeft   = this.getLeft() + (this.getWidth() - this.areaWidth) / HALF_DIVISOR;
        this.areaTop    = this.getTop() + (this.getHeight() - this.areaHeight) / HALF_DIVISOR;
    }

    /**
     * Writes the minimap outline of a world rectangle into the corners: its projected outline scaled into the map area.
     *
     * @param left   the world left edge
     * @param top    the world top edge
     * @param right  the world right edge
     * @param bottom the world bottom edge
     */
    private void outlineOnMinimap(float left, float top, float right, float bottom) {
        float scaleX = this.areaWidth / (this.camera.getBoundsRight() - this.camera.getBoundsLeft());
        float scaleY = this.areaHeight / (this.camera.getBoundsBottom() - this.camera.getBoundsTop());

        this.camera.getProjection().outlineFootprint(left, top, right, bottom, this.corners);

        for (int index = 0; index < WorldProjection.OUTLINE_LENGTH; index += COORDINATES_PER_CORNER) {
            this.corners[index]     = this.areaLeft + (this.corners[index] - this.camera.getBoundsLeft()) * scaleX;
            this.corners[index + 1] = this.areaTop + (this.corners[index + 1] - this.camera.getBoundsTop()) * scaleY;
        }
    }

    /**
     * Draws the local player's fog by tile over the terrain image; the fog image is uploaded again when a tile's fog colour changes.
     *
     * @param canvas the canvas that draws
     */
    private void drawFog(@NotNull Canvas canvas) {
        Player player = this.view.getLocalPlayer();

        if (player == null) {
            return;
        }

        GridTopology tiles = this.view.getTerrain().getTileGrid();
        int tileCount = tiles.getColumnCount() * tiles.getRowCount();
        int[] fog = this.nextTileFog.length == tileCount ? this.nextTileFog : new int[tileCount];
        boolean changed = this.fogImage == null || this.tileFog.length != tileCount;

        for (int tileY = 0; tileY < tiles.getRowCount(); tileY++) {
            for (int tileX = 0; tileX < tiles.getColumnCount(); tileX++) {
                int x = tiles.getCenterX(tileX, tileY);
                int y = tiles.getCenterY(tileX, tileY);
                int index = tileY * tiles.getColumnCount() + tileX;
                int color = this.view.isVisible(player, x, y) ? 0 : this.style.getFogColor(this.view.isExplored(player, x, y));

                fog[index] = color >>> Byte.SIZE | color << ALPHA_SHIFT;
                changed    = changed || fog[index] != this.tileFog[index];
            }
        }

        this.nextTileFog = this.tileFog;
        this.tileFog     = fog;

        Texture texture = this.fogImage;

        if (changed) {
            int[] pixels = new int[this.pixelTiles.length];

            for (int index = 0; index < pixels.length; index++) {
                int tile = this.pixelTiles[index];

                pixels[index] = tile >= 0 ? fog[tile] : 0;
            }

            if (texture != null) {
                texture.close();
            }

            texture       = canvas.uploadTexture(this.imageWidth, this.imageHeight, pixels);
            this.fogImage = texture;
        }

        if (texture != null) {
            canvas.drawTexture(texture, this.areaLeft, this.areaTop, this.areaWidth, this.areaHeight, OPAQUE_WHITE);
        }
    }

    private void drawUnits(@NotNull Canvas canvas) {
        Player player = this.view.getLocalPlayer();
        List<Unit> units = this.view.getUnits();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = this.view.getUnitView(unit);
            Player owner = unitView.getOwner();

            if (owner == null || !unitView.isPlaced() || player != null && !this.view.isUnitVisible(player, unit)) {
                continue;
            }

            this.outlineOnMinimap(unitView.getLeft(), unitView.getTop(), unitView.getRight() + 1, unitView.getBottom() + 1);

            float width = Math.max(QuadrilateralUtils.getWidth(this.corners), MINIMUM_DOT_SIZE);
            float height = Math.max(QuadrilateralUtils.getHeight(this.corners), MINIMUM_DOT_SIZE);

            canvas.fillRectangle(QuadrilateralUtils.getLeft(this.corners), QuadrilateralUtils.getTop(this.corners), width, height,
                                 this.style.getUnitColor(this.view, unit, owner));
        }
    }

    private void drawPings(@NotNull Canvas canvas) {
        for (int slot = 0; slot < this.pings.getSlotCount(); slot++) {
            MinimapPingKind kind = this.pings.findKind(slot);
            Player player = this.pings.findPlayer(slot);
            int color;

            if (kind != null) {
                color = kind.getColor();
            } else if (player != null) {
                color = this.view.getPlayerView(player).getColor() << Byte.SIZE | OPAQUE_ALPHA;
            } else {
                // A free slot holds neither a kind nor a player.
                continue;
            }

            float size = this.style.getPingSize(this.pings.getFrame(slot), this.pings.getFrameCount());

            this.outlineOnMinimap(this.pings.getX(slot), this.pings.getY(slot), this.pings.getX(slot), this.pings.getY(slot));
            canvas.drawRectangle(this.corners[0] - size / HALF_DIVISOR, this.corners[1] - size / HALF_DIVISOR, size, size, LINE_THICKNESS, color);
        }
    }

    /**
     * Called when a left press goes to the widget: moves the camera's center to the pointed place and begins the camera drag in the pointer
     * capture, which takes over the press.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the press activates nothing
     */
    @Override
    protected boolean onPressed(float x, float y) {
        UiLayer layer = this.getLayer();

        this.centerCamera(x + this.getLeft(), y + this.getTop());

        if (layer != null) {
            layer.cancelPress();
        }

        this.capture.begin(this.drag);

        return false;
    }

    private void centerCamera(float pointerX, float pointerY) {
        this.camera.centerOn(this.toWorldX(pointerX, pointerY), this.toWorldY(pointerX, pointerY));
    }

    /**
     * Disposes resources: releases the uploaded terrain and fog images.
     */
    @Override
    public void close() {
        this.closeImages();
    }

    private void closeImages() {
        Texture texture = this.image;
        Texture fog = this.fogImage;

        this.image    = null;
        this.fogImage = null;

        if (fog != null) {
            fog.close();
        }

        if (texture != null) {
            texture.close();
        }
    }
}

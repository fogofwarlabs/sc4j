package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.render.material.DrawStage;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpritePlacement;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws world sprites from resident sheets on a canvas, in stages: the passes of every sprite of a stage are drawn before the next stage
 * ({@link #flushStages}), so that the shadows ({@link DrawStage#SHADOW}) lie under every body ({@link DrawStage#BODY}). A drawer of a single
 * stage draws at once.
 * <p>
 * A draw picks the detail sheet of the canvas's pixel scale times the zoom, acquires the material's roles, picks the material the canvas draws
 * along the material's fallbacks ({@link StandardMaterials#findDrawn}), places the sheet's anchor on the projected world position at the zoom,
 * and leaves out a quad outside the viewport.
 */
public final class SpriteDrawer {
    /**
     * The engine's default stages: the shadows first, then the bodies. A game that draws shadows baked into each sprite draws the bodies only.
     */
    public static final @NotNull List<@NotNull DrawStage> DEFAULT_STAGES = List.of(DrawStage.SHADOW, DrawStage.BODY);

    private static boolean isIndexed(@NotNull SpriteSheet sheet) {
        SheetLayer color = sheet.findLayer(LayerRoles.COLOR);

        return color != null && color.getStorage() instanceof PixelStorage pixels && pixels.getPixelFormat() == PixelFormat.INDEXED_8;
    }


    private final @NotNull Canvas canvas;
    private final @NotNull List<@NotNull DrawStage> stages;

    private final @NotNull List<@NotNull SpriteDraw> recorded;
    private int recordedCount;

    private final float @NotNull [] corners;
    private final @NotNull Runnable flushHook;

    /**
     * Creates a {@link SpriteDrawer} instance of the default stages ({@link #DEFAULT_STAGES}).
     *
     * @param canvas the canvas the sprites are drawn on
     */
    public SpriteDrawer(@NotNull Canvas canvas) {
        this(canvas, DEFAULT_STAGES);
    }

    /**
     * Creates a {@link SpriteDrawer} instance.
     *
     * @param canvas the canvas the sprites are drawn on
     * @param stages the stages in drawing order, copied; the passes of other stages are not drawn
     * @throws IllegalArgumentException if there is no stage or a stage repeats
     */
    public SpriteDrawer(@NotNull Canvas canvas, @NotNull List<@NotNull DrawStage> stages) {
        List<DrawStage> copied = List.copyOf(stages);

        for (int index = 0; index < copied.size(); index++) {
            if (copied.indexOf(copied.get(index)) != index) {
                throw Exceptions.newIllegalArgumentException("The stage {0} repeats.", copied.get(index));
            }
        }

        if (copied.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A sprite drawer draws at least one stage.");
        }

        this.canvas = canvas;
        this.stages = copied;

        this.recorded      = new ArrayList<>();
        this.recordedCount = 0;

        this.corners   = new float[QuadrilateralUtils.CORNER_VALUES];
        this.flushHook = this::flushStages;
    }

    /**
     * @return the canvas the sprites are drawn on
     */
    public @NotNull Canvas getCanvas() {
        return this.canvas;
    }

    /**
     * @return the stages in drawing order, unmodifiable
     */
    public @NotNull List<@NotNull DrawStage> getStages() {
        return this.stages;
    }


    /**
     * Sets this drawer's flush as the before-commit hook of a pool ({@link ResidencyPool#setBeforeCommit}), so that no recorded draw samples a
     * texture the pool evicts or replaces while the drawer draws.
     *
     * @param pool the pool the drawn sheets are tracked in
     */
    public void attach(@NotNull ResidencyPool pool) {
        pool.setBeforeCommit(this.flushHook);
    }

    /**
     * Draws a frame of a sheet at a world position: sets the draw's textures, frame, material, position and pixels per unit and records it for
     * its stages; the draw's other values, such as its tint, team colour, palette, rotation and shadow, are the caller's. The draw may be reused
     * at once. A sheet whose colour layer is indexed is drawn only with a palette.
     *
     * @param sheets   the sheet with its detail sheets
     * @param frame    the index of the frame
     * @param material the material
     * @param worldX   the world x of the sheet's anchor
     * @param worldY   the world y of the sheet's anchor
     * @param viewport the frame's viewport
     * @param draw     the draw with the caller's values
     * @return {@code true} if the frame is drawn, empty or outside the viewport, {@code false} if the sheet is not resident or cannot be drawn
     * @throws IndexOutOfBoundsException if the sheet has no such frame
     */
    public boolean draw(@NotNull DetailSet<ResidentSheet> sheets, int frame, @NotNull SpriteMaterial material, float worldX, float worldY,
                        @NotNull ViewTransform viewport, @NotNull SpriteDraw draw) {
        float zoom = viewport.getZoom();
        ResidentSheet entry = sheets.find(this.canvas.getPixelScaleX() * zoom);
        SheetTextures textures = entry.acquire(material.getRoles());
        SpriteSheet sheet = entry.findSheet();

        if (textures == null || sheet == null || !textures.getRoles().contains(LayerRoles.COLOR) || draw.findPalette() == null && isIndexed(sheet)) {
            return false;
        }

        SpriteMaterial drawn = StandardMaterials.findDrawn(material, this.canvas, textures.getRoles());
        SpriteLayout layout = textures.getLayout();

        if (layout.getFrame(frame).isEmpty()) {
            return true;
        }

        draw.setTextures(textures);
        draw.setFrame(frame);
        draw.setMaterial(drawn != null ? drawn : StandardMaterials.COLOR);
        draw.setPosition(viewport.worldToScreenX(worldX, worldY), viewport.worldToScreenY(worldX, worldY));
        draw.setPixelsPerUnit(zoom / layout.getUnitsPerPixel());

        SpritePlacement.place(layout, frame, draw, this.corners);

        float offsetX = draw.getShadowOffsetX();
        float offsetY = draw.getShadowOffsetY();
        float left = QuadrilateralUtils.getLeft(this.corners) + Math.min(0, offsetX);
        float top = QuadrilateralUtils.getTop(this.corners) + Math.min(0, offsetY);
        float right = QuadrilateralUtils.getRight(this.corners) + Math.max(0, offsetX);
        float bottom = QuadrilateralUtils.getBottom(this.corners) + Math.max(0, offsetY);

        if (right < 0 || bottom < 0 || left > viewport.getWidth() || top > viewport.getHeight()) {
            return true;
        }

        if (this.stages.size() == 1) {
            draw.setStage(this.stages.getFirst());
            this.canvas.drawSprite(draw);

            return true;
        }

        if (this.recordedCount == this.recorded.size()) {
            this.recorded.add(new SpriteDraw());
        }

        this.recorded.get(this.recordedCount).set(draw);
        this.recordedCount++;

        return true;
    }

    /**
     * Draws the recorded draws stage by stage, each stage in the order of the draws, and forgets them.
     */
    public void flushStages() {
        int count = this.recordedCount;

        this.recordedCount = 0;

        for (DrawStage stage : this.stages) {
            for (int index = 0; index < count; index++) {
                SpriteDraw draw = this.recorded.get(index);

                draw.setStage(stage);
                this.canvas.drawSprite(draw);
            }
        }

        for (int index = 0; index < count; index++) {
            this.recorded.get(index).reset();
        }
    }
}

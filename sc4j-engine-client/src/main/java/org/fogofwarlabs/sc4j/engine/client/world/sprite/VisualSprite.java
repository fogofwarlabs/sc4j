package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the frames of a visual type from a sprite sheet laid out as a grid: one row per facing, row {@code 0} facing up on the screen and the rows
 * turning clockwise, and one column per frame number. The row follows the entity's heading turned to the screen
 * ({@link WorldProjection#toScreenDirection}); a sheet of one row has no facings.
 * <p>
 * The sheet is a resident sheet whose sheet is loaded, with detail sheets ({@link DetailSet}) of the same frames at a multiple of the size,
 * drawn with a material ({@link SpriteDrawer}).
 */
public final class VisualSprite {
    private static final int HALF = 2;

    private final @NotNull DetailSet<ResidentSheet> sheets;
    private final @NotNull SpriteSheet sheet;
    private final @NotNull SpriteMaterial material;
    private final int rowCount;
    private final int columnCount;

    private final int standingFrame;

    /**
     * Creates a {@link VisualSprite} instance.
     *
     * @param sheets        the resident sprite sheet with its detail sheets
     * @param material      the material the frames are drawn with
     * @param facings       the facing rows of the sheet's grid, {@code 1} for a sheet without facings
     * @param standingFrame the frame number an entity of the visual shows when it stands
     * @throws IllegalArgumentException if the sheet is not loaded or has no grid of the facing rows with the standing frame's column
     */
    public VisualSprite(@NotNull DetailSet<ResidentSheet> sheets, @NotNull SpriteMaterial material, int facings, int standingFrame) {
        SpriteSheet loaded = sheets.getResource().findSheet();

        if (loaded == null) {
            throw Exceptions.newIllegalArgumentException("The sprite sheet of a visual sprite is not loaded.");
        }

        int frameCount = loaded.getLayout().getFrameCount();

        if (facings < 1 || frameCount == 0 || frameCount % facings != 0 || standingFrame < 0 || standingFrame >= frameCount / facings) {
            throw Exceptions.newIllegalArgumentException("A sheet of {0} frames has no grid of {1} rows with the column {2}.",
                                                         frameCount, facings, standingFrame);
        }

        this.sheets      = sheets;
        this.sheet       = loaded;
        this.material    = material;
        this.rowCount    = facings;
        this.columnCount = frameCount / facings;

        this.standingFrame = standingFrame;
    }

    /**
     * @return the sprite sheet, at its own size
     */
    public @NotNull SpriteSheet getSheet() {
        return this.sheet;
    }

    /**
     * @return the resident sprite sheet with its detail sheets
     */
    public @NotNull DetailSet<ResidentSheet> getSheets() {
        return this.sheets;
    }

    /**
     * @return the material the frames are drawn with
     */
    public @NotNull SpriteMaterial getMaterial() {
        return this.material;
    }

    /**
     * @return the facing rows of the sheet's grid, {@code 1} for a sheet without facings
     */
    public int getRowCount() {
        return this.rowCount;
    }

    /**
     * @return the frame columns of the sheet's grid, the frame numbers of the visual
     */
    public int getColumnCount() {
        return this.columnCount;
    }


    /**
     * Selects the frame of the sheet an entity of the visual shows: the facing row nearest to the heading on the screen, halves rounded
     * clockwise, whatever the resolution of the heading.
     *
     * @param frame           the entity's frame number, read modulo the grid's columns
     * @param screenDirection the entity's heading on the screen, step {@code 0} up and clockwise
     * @return the frame index in the sheet
     */
    public int selectFrame(int frame, @NotNull Direction screenDirection) {
        long stepCount = screenDirection.getResolution().getStepCount();
        long turn = stepCount * HALF;
        int row = (int) (Math.floorMod(screenDirection.getStep() * this.rowCount * HALF + stepCount, turn * this.rowCount) / turn);

        return Math.min(row, this.rowCount - 1) * this.columnCount + Math.floorMod(frame, this.columnCount);
    }

    /**
     * Selects the frame an entity of the visual shows when it stands: the standing frame of the first facing row.
     *
     * @return the frame index in the sheet
     */
    public int selectStandingFrame() {
        return this.standingFrame;
    }
}

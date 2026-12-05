package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the frames of a visual type from its sprite sheet, laid out as a grid: one row per facing (row {@code 0} faces up on the screen, the
 * rows turn clockwise; a sheet of one row has no facings) and one column per frame number of the visual's animations. The simulation gives each
 * entity its frame number (the visual state of the animation system); the sprite picks the row from the entity's heading turned to the screen
 * through the projection ({@link WorldProjection#toScreenDirection}).
 * <p>
 * The sheet may have detail sheets ({@link DetailSet}) with the same frames at a multiple of the size; a layer places the sheet's frame and
 * draws its pixels from the detail of the drawing's pixels per sheet pixel.
 */
public final class VisualSprite {
    private static final int HALF = 2;

    private final @NotNull DetailSet<SpriteSheet> sheets;
    private final int rowCount;
    private final int columnCount;

    private final int standingFrame;

    /**
     * Creates a {@link VisualSprite} instance.
     *
     * @param sheets        the sprite sheet with its detail sheets
     * @param facings       the facing rows of the sheet's grid, {@code 1} for a sheet without facings
     * @param standingFrame the frame number an entity of the visual shows when it stands, such as the ghost of a building before it is placed
     * @throws IllegalArgumentException if the facings are not positive or do not divide the sheet's frames, or the standing frame is outside the grid's columns
     */
    public VisualSprite(@NotNull DetailSet<SpriteSheet> sheets, int facings, int standingFrame) {
        int frameCount = sheets.getResource().getFrameCount();

        if (facings < 1 || frameCount == 0 || frameCount % facings != 0 || standingFrame < 0 || standingFrame >= frameCount / facings) {
            throw Exceptions.newIllegalArgumentException("A sheet of {0} frames has no grid of {1} rows with the column {2}.",
                                                         frameCount, facings, standingFrame);
        }

        this.sheets      = sheets;
        this.rowCount    = facings;
        this.columnCount = frameCount / facings;

        this.standingFrame = standingFrame;
    }

    /**
     * @return the sprite sheet, at its own size
     */
    public @NotNull SpriteSheet getSheet() {
        return this.sheets.getResource();
    }

    /**
     * @return the sprite sheet with its detail sheets
     */
    public @NotNull DetailSet<SpriteSheet> getSheets() {
        return this.sheets;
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
     * Selects the frame of an entity of the visual that stands, for example the ghost of a building before it is placed: the standing frame
     * of the first facing row.
     *
     * @return the frame index in the sheet
     */
    public int selectStandingFrame() {
        return this.standingFrame;
    }
}

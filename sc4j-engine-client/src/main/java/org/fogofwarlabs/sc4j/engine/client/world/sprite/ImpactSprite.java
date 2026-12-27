package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the impact a projectile's flight ends in: the frames of its sheet play once, one every {@link #getStepTicks()} ticks, with the sheet's
 * anchor on the impact's ground position, drawn with a material ({@link SpriteDrawer}). The sheet is a resident sheet whose sheet is loaded,
 * with detail sheets ({@link DetailSet}).
 */
public final class ImpactSprite {
    private static final int NO_FRAME = -1;

    private final @NotNull DetailSet<ResidentSheet> sheets;
    private final @NotNull SpriteSheet sheet;
    private final @NotNull SpriteMaterial material;
    private final int stepTicks;

    /**
     * Creates an {@link ImpactSprite} instance.
     *
     * @param sheets    the resident sheet of the impact with its detail sheets
     * @param material  the material the frames are drawn with
     * @param stepTicks the ticks each frame shows, at least {@code 1}
     * @throws IllegalArgumentException if the sheet is not loaded or the step is below {@code 1}
     */
    public ImpactSprite(@NotNull DetailSet<ResidentSheet> sheets, @NotNull SpriteMaterial material, int stepTicks) {
        SpriteSheet loaded = sheets.getResource().findSheet();

        if (loaded == null) {
            throw Exceptions.newIllegalArgumentException("The sprite sheet of an impact sprite is not loaded.");
        }

        if (stepTicks < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid ticks per impact frame: {0}", stepTicks);
        }

        this.sheets    = sheets;
        this.sheet     = loaded;
        this.material  = material;
        this.stepTicks = stepTicks;
    }

    /**
     * @return the sheet of the impact, at its own size
     */
    public @NotNull SpriteSheet getSheet() {
        return this.sheet;
    }

    /**
     * @return the resident sheet of the impact with its detail sheets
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
     * @return the ticks each frame shows
     */
    public int getStepTicks() {
        return this.stepTicks;
    }


    /**
     * Selects the frame of the impact.
     *
     * @param elapsedTicks the ticks since the flight ended
     * @return the frame index in the sheet, or {@code -1} once the impact played
     */
    public int selectFrame(int elapsedTicks) {
        int frameIndex = elapsedTicks / this.stepTicks;

        return elapsedTicks < 0 || frameIndex >= this.getSheet().getLayout().getFrameCount() ? NO_FRAME : frameIndex;
    }
}

package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the impact a projectile's flight ends in, a presentation effect of the client: the frames of its sheet play once, one every
 * {@link #getStepTicks()} ticks, where the flight ended. The sheet's anchor is the impact's ground position; it may have detail sheets
 * ({@link DetailSet}), drawn like those of a {@link VisualSprite}.
 */
public final class ImpactSprite {
    private static final int NO_FRAME = -1;

    private final @NotNull DetailSet<SpriteSheet> sheets;
    private final int stepTicks;

    /**
     * Creates an {@link ImpactSprite} instance.
     *
     * @param sheets    the sheet of the impact with its detail sheets
     * @param stepTicks the ticks each frame shows, at least {@code 1}
     * @throws IllegalArgumentException if the step is below {@code 1}
     */
    public ImpactSprite(@NotNull DetailSet<SpriteSheet> sheets, int stepTicks) {
        if (stepTicks < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid ticks per impact frame: {0}", stepTicks);
        }

        this.sheets    = sheets;
        this.stepTicks = stepTicks;
    }

    /**
     * @return the sheet of the impact, at its own size
     */
    public @NotNull SpriteSheet getSheet() {
        return this.sheets.getResource();
    }

    /**
     * @return the sheet of the impact with its detail sheets
     */
    public @NotNull DetailSet<SpriteSheet> getSheets() {
        return this.sheets;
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

        return elapsedTicks < 0 || frameIndex >= this.getSheet().getFrameCount() ? NO_FRAME : frameIndex;
    }
}

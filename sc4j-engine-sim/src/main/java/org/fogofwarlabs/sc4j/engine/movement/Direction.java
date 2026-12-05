package org.fogofwarlabs.sc4j.engine.movement;

import org.jetbrains.annotations.NotNull;

/**
 * Holds one direction of a {@link DirectionResolution}: a step of a full turn, clockwise from up. The resolution creates each direction once,
 * so directions of one resolution compare by identity.
 */
public final class Direction {
    /**
     * The scale of the doubled step products that round a converted step to the nearest step.
     */
    private static final long ROUNDING_SCALE = 2L;

    private final @NotNull DirectionResolution resolution;
    private final int step;

    /**
     * Creates a {@link Direction} instance.
     *
     * @param resolution the resolution
     * @param step       the step, {@code 0} up to the resolution's step count less one
     */
    Direction(@NotNull DirectionResolution resolution, int step) {
        this.resolution = resolution;
        this.step       = step;
    }

    /**
     * @return the resolution of the direction
     */
    public @NotNull DirectionResolution getResolution() {
        return this.resolution;
    }

    /**
     * @return the step of the direction, {@code 0} up to the resolution's step count less one
     */
    public int getStep() {
        return this.step;
    }


    /**
     * Returns the nearest direction of another resolution, halves rounded clockwise.
     *
     * @param other the other resolution
     * @return the direction in the other resolution
     */
    public @NotNull Direction toResolution(@NotNull DirectionResolution other) {
        int count = this.resolution.getStepCount();

        return other.get((int) (((long) this.step * other.getStepCount() * ROUNDING_SCALE + count) / (count * ROUNDING_SCALE)));
    }

    /**
     * @return the step and the step count, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.step + "/" + this.resolution.getStepCount();
    }
}

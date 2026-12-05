package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the resolution of the directions of a motion model: the number of direction steps of a full turn, growing clockwise from up, and the
 * arithmetic of steps. Every {@link Direction} of the resolution exists once ({@link #get}), so reading a direction allocates nothing.
 */
public final class DirectionResolution {
    /**
     * The number of quarter turns of a full turn.
     */
    private static final int QUARTERS = 4;
    /**
     * The number of half turns of a full turn.
     */
    private static final int HALVES = 2;

    private final int stepCount;

    private final @NotNull Direction @NotNull [] directions;

    /**
     * Creates a {@link DirectionResolution} instance.
     *
     * @param stepCount the number of direction steps of a full turn, a multiple of four, at least four
     * @throws IllegalArgumentException if the step count is below four or not a multiple of four
     */
    public DirectionResolution(int stepCount) {
        if (stepCount < QUARTERS || stepCount % QUARTERS != 0) {
            throw Exceptions.newIllegalArgumentException("Invalid direction step count: {0}", stepCount);
        }

        this.stepCount = stepCount;

        this.directions = new Direction[stepCount];

        for (int step = 0; step < stepCount; step++) {
            this.directions[step] = new Direction(this, step);
        }
    }

    /**
     * @return the number of direction steps of a full turn
     */
    public int getStepCount() {
        return this.stepCount;
    }

    /**
     * Returns the direction of a step.
     *
     * @param step the step, any number of turns away
     * @return the direction of the step normalized to one turn
     */
    public @NotNull Direction get(int step) {
        return this.directions[this.normalize(step)];
    }


    /**
     * Normalizes a step to one turn.
     *
     * @param step the step, any number of turns away
     * @return the step, {@code 0} up to the step count less one
     */
    public int normalize(int step) {
        return Math.floorMod(step, this.stepCount);
    }

    /**
     * Returns the shortest turn from one step to another: positive clockwise, from minus half a turn up to less than half a turn.
     *
     * @param from the step turned from
     * @param to   the step turned to
     * @return the signed number of steps
     */
    public int getTurnDifference(int from, int to) {
        int difference = this.normalize(to - from);

        return difference >= this.stepCount / HALVES ? difference - this.stepCount : difference;
    }

    /**
     * Turns a step toward another by at most a turn rate, the shorter way.
     *
     * @param from     the step turned from
     * @param to       the step turned to
     * @param turnRate the largest number of steps of the turn
     * @return the step after the turn, normalized to one turn
     */
    public int turnToward(int from, int to, int turnRate) {
        return this.normalize(from + Math.max(-turnRate, Math.min(turnRate, this.getTurnDifference(from, to))));
    }

    /**
     * @return the step count, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.stepCount + " steps";
    }
}

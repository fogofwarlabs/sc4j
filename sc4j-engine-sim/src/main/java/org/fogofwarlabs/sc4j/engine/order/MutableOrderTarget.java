package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds an {@link OrderTarget} whose values change: the reusable form a behavior, a system or a computer player keeps for the orders it gives in a
 * hot path. It is refilled before each order; the order system copies what it keeps, so the same instance serves the next order. Aiming the target
 * drops its operand; an operand is set after the aim ({@link #setOperand}).
 */
public final class MutableOrderTarget extends OrderTarget {
    /**
     * Creates a {@link MutableOrderTarget} instance aimed at nothing.
     */
    public MutableOrderTarget() {
        super();
    }


    /**
     * Sets the target to nothing.
     *
     * @return this instance for chaining
     */
    public @NotNull MutableOrderTarget setNone() {
        this.assign(false, 0, 0, null);

        return this;
    }

    /**
     * Sets the target to a point.
     *
     * @param x the x coordinate of the point
     * @param y the y coordinate of the point
     * @return this instance for chaining
     */
    public @NotNull MutableOrderTarget setPoint(int x, int y) {
        this.assign(true, x, y, null);

        return this;
    }

    /**
     * Sets the target to a unit, without a point of its own.
     *
     * @param unit the target unit
     * @return this instance for chaining
     */
    public @NotNull MutableOrderTarget setUnit(@NotNull Unit unit) {
        this.assign(false, 0, 0, unit);

        return this;
    }

    /**
     * Sets the target to a point and, if there is one, a unit at it.
     *
     * @param x    the x coordinate of the point
     * @param y    the y coordinate of the point
     * @param unit the target unit, or {@code null} for a point target
     * @return this instance for chaining
     */
    public @NotNull MutableOrderTarget set(int x, int y, @Nullable Unit unit) {
        this.assign(true, x, y, unit);

        return this;
    }

    /**
     * Sets the target to the values of another target, its operand included.
     *
     * @param target the target to copy
     * @return this instance for chaining
     */
    public @NotNull MutableOrderTarget set(@NotNull OrderTarget target) {
        if (target.hasPoint()) {
            this.assign(true, target.getX(), target.getY(), target.getUnit());
        } else {
            this.assign(false, 0, 0, target.getUnit());
        }

        this.assignOperand(target.getOperand());

        return this;
    }

    /**
     * Sets the content operand of the order, keeping the aim.
     *
     * @param operand the content operand, or {@code null} for none
     * @return this instance for chaining
     */
    public @NotNull MutableOrderTarget setOperand(@Nullable ContentType operand) {
        this.assignOperand(operand);

        return this;
    }
}

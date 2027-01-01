package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Names what an order is aimed at: nothing, a point, a unit, or a point and a unit. Positions are world units; a unit target without a point
 * stands at the unit's position.
 * <p>
 * A target may carry a content operand ({@link #findOperand()}), such as the building type of a build order or the type a unit morphs into. The
 * order system keeps it with the order ({@link OrderSystem#findOrderOperand}).
 * <p>
 * The factories create read-only targets; {@link MutableOrderTarget} is the reusable form. The order system copies what it keeps of a target.
 * Targets compare by their point, unit and operand.
 */
public class OrderTarget {
    /**
     * The target of an order aimed at nothing.
     */
    public static final @NotNull OrderTarget NONE = new OrderTarget();

    /**
     * The odd multiplier that combines the hash codes of the values.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates an {@link OrderTarget} instance of a point.
     *
     * @param x the x coordinate of the point
     * @param y the y coordinate of the point
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget ofPoint(int x, int y) {
        OrderTarget target = new OrderTarget();

        target.assign(true, x, y, null);

        return target;
    }

    /**
     * Creates an {@link OrderTarget} instance of a unit, without a point of its own.
     *
     * @param unit the target unit
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget ofUnit(@NotNull Unit unit) {
        OrderTarget target = new OrderTarget();

        target.assign(false, 0, 0, unit);

        return target;
    }

    /**
     * Creates an {@link OrderTarget} instance of a point and, if there is one, a unit at it.
     *
     * @param x    the x coordinate of the point
     * @param y    the y coordinate of the point
     * @param unit the target unit, or {@code null} for a point target
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget of(int x, int y, @Nullable Unit unit) {
        return of(x, y, unit, null);
    }

    /**
     * Creates an {@link OrderTarget} instance of a point and, if there is one, a unit at it, with a content operand.
     *
     * @param x       the x coordinate of the point
     * @param y       the y coordinate of the point
     * @param unit    the target unit, or {@code null} for a point target
     * @param operand the content operand of the order, or {@code null} for none
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget of(int x, int y, @Nullable Unit unit, @Nullable ContentType operand) {
        OrderTarget target = new OrderTarget();

        target.assign(true, x, y, unit);
        target.assignOperand(operand);

        return target;
    }

    /**
     * Creates an {@link OrderTarget} instance aimed at nothing that carries a content operand, such as the type a unit morphs into.
     *
     * @param operand the content operand of the order
     * @return the created {@link OrderTarget} instance
     */
    public static @NotNull OrderTarget ofOperand(@NotNull ContentType operand) {
        OrderTarget target = new OrderTarget();

        target.assignOperand(operand);

        return target;
    }

    private boolean point;
    private int x;
    private int y;
    private @Nullable Unit unit;

    private @Nullable ContentType operand;

    /**
     * Creates an {@link OrderTarget} instance aimed at nothing.
     */
    OrderTarget() {
        this.point = false;
        this.x     = 0;
        this.y     = 0;
        this.unit  = null;

        this.operand = null;
    }

    /**
     * @return {@code true} if the target names neither a point nor a unit, {@code false} otherwise
     */
    public boolean isNone() {
        return !this.point && this.unit == null;
    }

    /**
     * @return {@code true} if the target names a point of its own, {@code false} otherwise
     */
    public boolean hasPoint() {
        return this.point;
    }

    /**
     * @return {@code true} if the target names a unit, {@code false} otherwise
     */
    public boolean hasUnit() {
        return this.unit != null;
    }

    /**
     * @return the x coordinate of the point, of the target unit's position for a unit without a point, {@code 0} for nothing
     */
    public int getX() {
        Unit target = this.unit;

        return this.point || target == null ? this.x : target.getPositionX();
    }

    /**
     * @return the y coordinate of the point, of the target unit's position for a unit without a point, {@code 0} for nothing
     */
    public int getY() {
        Unit target = this.unit;

        return this.point || target == null ? this.y : target.getPositionY();
    }

    /**
     * @return the target unit, or {@code null} if the target names none
     */
    public @Nullable Unit findUnit() {
        return this.unit;
    }

    /**
     * @return the content operand of the order, such as the building type of a build order, or {@code null} if the target carries none
     */
    public @Nullable ContentType findOperand() {
        return this.operand;
    }

    /**
     * Finds the content operand of the order if it is of a kind.
     *
     * @param <T>  the type class of the kind
     * @param kind the content kind
     * @return the operand, or {@code null} if the target carries none or one of another kind
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @Nullable T findOperand(@NotNull ContentKind<T> kind) {
        ContentType value = this.operand;

        // An identity of a kind is an instance of the kind's type class.
        return value != null && value.getKind() == kind ? (T) value : null;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is a target with the same point, unit and operand, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof OrderTarget target &&
               target.point == this.point &&
               target.x == this.x &&
               target.y == this.y &&
               target.unit == this.unit &&
               target.operand == this.operand;
    }

    /**
     * @return the hash of the point, the unit and the operand
     */
    @Override
    public int hashCode() {
        int hash = Boolean.hashCode(this.point);

        hash = HASH_MULTIPLIER * hash + this.x;
        hash = HASH_MULTIPLIER * hash + this.y;
        hash = HASH_MULTIPLIER * hash + Objects.hashCode(this.unit);
        hash = HASH_MULTIPLIER * hash + Objects.hashCode(this.operand);

        return hash;
    }

    /**
     * @return the point, the unit and the operand, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        Unit target = this.unit;
        ContentType value = this.operand;
        String unitText = target != null ? "unit " + target.getIndex() : "no unit";
        String operandText = value != null ? ", " + value : "";

        return this.point ? "(" + this.x + ", " + this.y + ", " + unitText + operandText + ")" : "(" + unitText + operandText + ")";
    }

    /**
     * Replaces the point and the unit of the target and drops its operand.
     *
     * @param point whether the target names a point of its own
     * @param x     the x coordinate of the point, {@code 0} without one
     * @param y     the y coordinate of the point, {@code 0} without one
     * @param unit  the target unit, or {@code null} for none
     */
    final void assign(boolean point, int x, int y, @Nullable Unit unit) {
        this.point = point;
        this.x     = x;
        this.y     = y;
        this.unit  = unit;

        this.operand = null;
    }

    /**
     * Replaces the content operand of the target.
     *
     * @param operand the content operand, or {@code null} for none
     */
    final void assignOperand(@Nullable ContentType operand) {
        this.operand = operand;
    }
}

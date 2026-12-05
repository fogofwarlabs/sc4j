package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the decoded payload of one order command of an {@link IssueOrderCommandType}: a reference to the ordered unit, the index of the order
 * type in the game content, the target (whether it has a point, the point, a reference to the target unit), the content operand of the target
 * (the index of its kind among the content's kinds and its index in the kind) and whether the order is queued. A command carries references and
 * indices, because it is read without a game; {@link IssueOrderCommandType#create} makes them from the objects and
 * {@link IssueOrderCommandType#execute} resolves them against the game.
 */
public final class IssueOrderCommand {
    private final @NotNull EntityRef<Unit> unit;
    private final int orderTypeIndex;

    private final boolean targetPoint;
    private final int targetX;
    private final int targetY;
    private final @Nullable EntityRef<Unit> targetUnit;

    private final int operandKindIndex;
    private final int operandIndex;

    private final boolean queued;

    /**
     * Creates an {@link IssueOrderCommand} instance.
     *
     * @param unit             the reference to the ordered unit in the game's unit pool
     * @param orderTypeIndex   the index of the order type in the game content
     * @param targetPoint      whether the target has a point
     * @param targetX          the x coordinate of the target point, {@code 0} without one
     * @param targetY          the y coordinate of the target point, {@code 0} without one
     * @param targetUnit       the reference to the target unit, or {@code null} for none
     * @param operandKindIndex the index of the operand's kind among the content's kinds, {@link TypeRegistry#NO_INDEX} for no operand
     * @param operandIndex     the index of the operand in its kind, {@code 0} without one
     * @param queued           whether the order is queued after the unit's orders instead of replacing them
     */
    public IssueOrderCommand(@NotNull EntityRef<Unit> unit, int orderTypeIndex,
                             boolean targetPoint, int targetX, int targetY, @Nullable EntityRef<Unit> targetUnit,
                             int operandKindIndex, int operandIndex,
                             boolean queued) {
        this.unit           = unit;
        this.orderTypeIndex = orderTypeIndex;

        this.targetPoint = targetPoint;
        this.targetX     = targetX;
        this.targetY     = targetY;
        this.targetUnit  = targetUnit;

        this.operandKindIndex = operandKindIndex;
        this.operandIndex     = operandIndex;

        this.queued = queued;
    }

    /**
     * @return the reference to the ordered unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getUnit() {
        return this.unit;
    }

    /**
     * @return the index of the order type in the game content
     */
    public int getOrderTypeIndex() {
        return this.orderTypeIndex;
    }

    /**
     * @return {@code true} if the target has a point, {@code false} for a target of nothing or of a unit alone
     */
    public boolean hasTargetPoint() {
        return this.targetPoint;
    }

    /**
     * @return the x coordinate of the target point, {@code 0} without one
     */
    public int getTargetX() {
        return this.targetX;
    }

    /**
     * @return the y coordinate of the target point, {@code 0} without one
     */
    public int getTargetY() {
        return this.targetY;
    }

    /**
     * @return the reference to the target unit, or {@code null} for none
     */
    public @Nullable EntityRef<Unit> getTargetUnit() {
        return this.targetUnit;
    }

    /**
     * @return {@code true} if the target carries a content operand, {@code false} otherwise
     */
    public boolean hasOperand() {
        return this.operandKindIndex != TypeRegistry.NO_INDEX;
    }

    /**
     * @return the index of the operand's kind among the content's kinds, {@link TypeRegistry#NO_INDEX} for no operand
     */
    public int getOperandKindIndex() {
        return this.operandKindIndex;
    }

    /**
     * @return the index of the operand in its kind, {@code 0} without one
     */
    public int getOperandIndex() {
        return this.operandIndex;
    }

    /**
     * @return {@code true} if the order is queued after the unit's orders, {@code false} if it replaces them
     */
    public boolean isQueued() {
        return this.queued;
    }
}

package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.jetbrains.annotations.NotNull;

/**
 * Names the orders the engine has behaviors, buttons and texts for. The content declares those it uses as order types of these names
 * ({@link StandardOrders#find}).
 */
public enum StandardOrder {
    /**
     * Does nothing.
     */
    IDLE("idle", OrderTargetKind.NONE),

    /**
     * Attacks what comes near.
     */
    GUARD("guard", OrderTargetKind.NONE),

    /**
     * Moves to a point or after a unit.
     */
    MOVE("move", OrderTargetKind.POINT_OR_UNIT),

    /**
     * Ends the orders.
     */
    STOP("stop", OrderTargetKind.NONE),

    /**
     * Attacks one target.
     */
    ATTACK("attack", OrderTargetKind.UNIT),

    /**
     * Moves and fights the enemies on the way.
     */
    ATTACK_MOVE("attack-move", OrderTargetKind.POINT),

    /**
     * Moves between two points and fights on the way.
     */
    PATROL("patrol", OrderTargetKind.POINT),

    /**
     * Stays and attacks what is in range.
     */
    HOLD_POSITION("hold-position", OrderTargetKind.NONE),

    /**
     * Gathers from a resource container.
     */
    GATHER("gather", OrderTargetKind.UNIT),

    /**
     * Carries a worker's load to a drop-off.
     */
    RETURN_RESOURCES("return-resources", OrderTargetKind.NONE),

    /**
     * Constructs a building at a point.
     */
    BUILD("build", OrderTargetKind.POINT),

    /**
     * Brings a unit and its target unit together and loads one into the other.
     */
    LOAD("load", OrderTargetKind.UNIT),

    /**
     * Sets a container's passengers down at a point.
     */
    UNLOAD("unload", OrderTargetKind.POINT);

    private final @NotNull String name;
    private final @NotNull OrderTargetKind targetKind;

    StandardOrder(@NotNull String name, @NotNull OrderTargetKind targetKind) {
        this.name       = name;
        this.targetKind = targetKind;
    }

    /**
     * @return the name of the order type in the mod's namespace, such as {@code "attack-move"}
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the target kind of the order type's default definition
     */
    public @NotNull OrderTargetKind getTargetKind() {
        return this.targetKind;
    }
}

package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes a unit the map places before the game starts: its type, the map player slot that owns it, its position in world units and, for a
 * resource container such as a gold mine, the resources it holds. The mod's own unit properties (hit points, states) stay in its map data.
 * <p>
 * The resources are a kind with an amount, the amount {@code 0} for an emptied container; a unit without a kind holds what the game's harvest
 * system gives its type, which the map leaves untouched.
 */
public final class PreplacedUnit {
    private final @NotNull UnitType type;
    private final int ownerSlotIndex;

    private final int x;
    private final int y;

    private final @Nullable ResourceKind resourceKind;
    private final int resourceAmount;

    /**
     * Creates a {@link PreplacedUnit} instance that holds no resources.
     *
     * @param type           the unit type
     * @param ownerSlotIndex the map player slot that owns the unit, at least {@code 0}
     * @param x              the x coordinate in world units
     * @param y              the y coordinate in world units
     * @throws IllegalArgumentException if the slot is negative
     */
    public PreplacedUnit(@NotNull UnitType type, int ownerSlotIndex, int x, int y) {
        this(type, ownerSlotIndex, x, y, null, 0);
    }

    /**
     * Creates a {@link PreplacedUnit} instance.
     *
     * @param type           the unit type
     * @param ownerSlotIndex the map player slot that owns the unit, at least {@code 0}
     * @param x              the x coordinate in world units
     * @param y              the y coordinate in world units
     * @param resourceKind   the kind of the resources the unit holds, or {@code null} for what the game gives the type
     * @param resourceAmount the amount of the resources, at least {@code 0} with a kind ({@code 0} for an emptied container) and {@code 0} without
     * @throws IllegalArgumentException if the slot is negative or the amount does not fit the kind
     */
    public PreplacedUnit(@NotNull UnitType type, int ownerSlotIndex, int x, int y, @Nullable ResourceKind resourceKind, int resourceAmount) {
        if (ownerSlotIndex < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid preplaced unit owner slot: {0}", ownerSlotIndex);
        }

        if (resourceKind != null ? resourceAmount < 0 : resourceAmount != 0) {
            throw Exceptions.newIllegalArgumentException("Invalid amount of the resources of a preplaced unit: {0}", resourceAmount);
        }

        this.type           = type;
        this.ownerSlotIndex = ownerSlotIndex;

        this.x = x;
        this.y = y;

        this.resourceKind   = resourceKind;
        this.resourceAmount = resourceAmount;
    }

    /**
     * @return the unit type
     */
    public @NotNull UnitType getType() {
        return this.type;
    }

    /**
     * @return the map player slot that owns the unit
     */
    public int getOwnerSlotIndex() {
        return this.ownerSlotIndex;
    }

    /**
     * @return the x coordinate in world units
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the y coordinate in world units
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the kind of the resources the unit holds, or {@code null} if the map names none and the unit holds what the game gives its type
     */
    public @Nullable ResourceKind getResourceKind() {
        return this.resourceKind;
    }

    /**
     * @return the amount of the resources the unit holds, {@code 0} for an emptied container and without a kind
     */
    public int getResourceAmount() {
        return this.resourceAmount;
    }
}

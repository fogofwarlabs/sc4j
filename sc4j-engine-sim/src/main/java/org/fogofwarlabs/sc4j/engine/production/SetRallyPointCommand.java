package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the decoded payload of one command of a {@link SetRallyPointCommandType}: a reference to the producing unit, the rally point and, for a
 * rally point on a unit, a reference to the target unit. A command carries references, because it is read without a game;
 * {@link SetRallyPointCommandType#create} makes it from the units and {@link SetRallyPointCommandType#execute} resolves them against the game.
 */
public final class SetRallyPointCommand {
    private final @NotNull EntityRef<Unit> producer;

    private final int x;
    private final int y;
    private final @Nullable EntityRef<Unit> target;

    /**
     * Creates a {@link SetRallyPointCommand} instance of a rally point on a point.
     *
     * @param producer the reference to the producing unit in the game's unit pool
     * @param x        the x coordinate of the rally point in world units
     * @param y        the y coordinate of the rally point in world units
     */
    public SetRallyPointCommand(@NotNull EntityRef<Unit> producer, int x, int y) {
        this(producer, x, y, null);
    }

    /**
     * Creates a {@link SetRallyPointCommand} instance.
     *
     * @param producer the reference to the producing unit in the game's unit pool
     * @param x        the x coordinate of the rally point in world units, the target's position for a rally point on a unit
     * @param y        the y coordinate of the rally point in world units, the target's position for a rally point on a unit
     * @param target   the reference to the target unit in the game's unit pool, or {@code null} for a rally point on a point
     */
    public SetRallyPointCommand(@NotNull EntityRef<Unit> producer, int x, int y, @Nullable EntityRef<Unit> target) {
        this.producer = producer;

        this.x      = x;
        this.y      = y;
        this.target = target;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }

    /**
     * @return the x coordinate of the rally point in world units
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the y coordinate of the rally point in world units
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the reference to the target unit in the game's unit pool, or {@code null} for a rally point on a point
     */
    public @Nullable EntityRef<Unit> findTarget() {
        return this.target;
    }
}

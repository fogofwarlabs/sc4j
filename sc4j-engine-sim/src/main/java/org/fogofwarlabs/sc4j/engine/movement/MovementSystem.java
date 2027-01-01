package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves units: destinations, target following, stopping, turning and speed. It uses the pathfinding and collision systems.
 * <p>
 * Units are the entities of the unit pool ({@link Unit#KIND}). Positions are world units. An implementation may keep the motion of the units in
 * a {@link MotionState} it declares as unit columns. A unit in the game off the map ({@link Unit#isInWorld()}) is not moved.
 * <p>
 * Determinism contract: the motion step runs once per unit and running tick, in pool order, and draws random values only from the game's
 * random generator with the sources the implementation documents. The operations of the interface change only the moved unit's movement
 * state and allocate nothing; only {@link #recalculateSpeed} may run an animation program, within the run budget of the animation system,
 * and draw what that program draws.
 * <p>
 * An immovable unit ({@link #isImmovable}) holds its position: the collision system does not push it and a building site does not count on it to
 * move away. It stays immovable until it gets a destination or is set movable.
 * <p>
 * The engine default implementation ({@link StandardMovementSystem}) is also a {@link TickPhase} listed by the system's key; an implementation
 * may instead run the step from another system's phase.
 * <p>
 * Events: an implementation that calculates motion steps asks {@link UnitSteppingEvent} before it commits the step of a unit. The change methods
 * an implementation cannot do throw {@link UnsupportedOperationException}.
 */
public interface MovementSystem extends GameSystem {
    /**
     * The key of the movement system.
     */
    @NotNull SystemKey<MovementSystem> KEY = SystemKey.of("movement", MovementSystem.class);

    /**
     * Returns the engine motion state of the units, for the engine's own systems and views; a game changes motion through the change methods.
     * <p>
     * The default returns {@code null}.
     *
     * @return the motion state of the units, with this system's direction resolution, or {@code null} if the system keeps its own motion model
     */
    @ApiStatus.Internal
    default @Nullable MotionState findMotionState() {
        return null;
    }

    /**
     * Returns the engine motion state of the units, for the engine's own systems and views.
     *
     * @return the motion state of the units
     * @throws IllegalStateException if the system keeps its own motion model
     */
    @ApiStatus.Internal
    default @NotNull MotionState requireMotionState() {
        MotionState motion = this.findMotionState();

        if (motion == null) {
            throw Exceptions.newIllegalStateException("The movement system {0} keeps its own motion model.", this);
        }

        return motion;
    }


    /**
     * Puts a unit at a position without a motion step: its position, its place in the spatial index and its exact position in the motion state
     * change together. The destination, the speed and the heading stay: a unit that heads somewhere goes on from the new position. A caller that
     * wants the unit to stay there stops it afterwards ({@link #stop}).
     *
     * @param unit the unit in the game
     * @param x    the x coordinate in world units
     * @param y    the y coordinate in world units
     */
    void place(@NotNull Unit unit, int x, int y);

    /**
     * Moves a unit by an offset together with where it heads: its position as {@link #place} puts it, and its destination, its waypoint and the
     * point it turns towards by the same offset. The speed and the heading stay.
     * <p>
     * The default throws {@link UnsupportedOperationException}.
     *
     * @param unit    the unit in the game
     * @param offsetX the horizontal offset in world units
     * @param offsetY the vertical offset in world units
     * @throws UnsupportedOperationException if the implementation cannot move a unit with its destination
     */
    default void translate(@NotNull Unit unit, int offsetX, int offsetY) {
        throw Exceptions.newUnsupportedOperationException("The movement system {0} cannot move a unit with its destination.", this);
    }

    /**
     * Sets the point a unit moves to; the motion starts in its next update.
     *
     * @param unit the unit
     * @param x    the x coordinate of the destination
     * @param y    the y coordinate of the destination
     */
    void setDestination(@NotNull Unit unit, int x, int y);

    /**
     * Makes a unit follow another unit: the destination follows the target's position in each update.
     *
     * @param unit       the unit
     * @param targetUnit the unit to follow
     */
    void setTargetUnit(@NotNull Unit unit, @NotNull Unit targetUnit);

    /**
     * Stops a unit where it is: the destination becomes its position and its speed becomes {@code 0}.
     *
     * @param unit the unit
     */
    void stop(@NotNull Unit unit);

    /**
     * Turns a unit towards a direction without moving it.
     *
     * @param unit      the unit
     * @param direction the direction, of the resolution of the motion state ({@link MotionState#getDirectionResolution()})
     */
    void turnTo(@NotNull Unit unit, @NotNull Direction direction);

    /**
     * Turns a unit to a direction at once, without moving it: its heading and its target heading become the direction. A unit that stands keeps
     * facing the direction until it gets a destination or a turn.
     * <p>
     * The default throws {@link UnsupportedOperationException}.
     *
     * @param unit      the unit
     * @param direction the direction, of the resolution of the motion state ({@link MotionState#getDirectionResolution()})
     * @throws UnsupportedOperationException if the implementation cannot turn a unit at once
     */
    default void setHeading(@NotNull Unit unit, @NotNull Direction direction) {
        throw Exceptions.newUnsupportedOperationException("The movement system {0} cannot turn a unit at once.", this);
    }

    /**
     * Sets the speed a unit moves at now; its next motion step accelerates or brakes from it.
     * <p>
     * The default throws {@link UnsupportedOperationException}.
     *
     * @param unit  the unit
     * @param speed the speed in fixed-point world units per tick
     * @throws UnsupportedOperationException if the implementation cannot set the speed of a unit
     */
    default void setSpeed(@NotNull Unit unit, int speed) {
        throw Exceptions.newUnsupportedOperationException("The movement system {0} cannot set the speed of a unit.", this);
    }

    /**
     * Checks whether a unit stands at its destination.
     *
     * @param unit the unit
     * @return {@code true} if the unit reached its destination and does not move, {@code false} otherwise
     */
    boolean isAtDestination(@NotNull Unit unit);

    /**
     * Checks whether a unit holds its position: the collision system does not push it and a building site does not count on it to move away.
     * <p>
     * The default throws {@link UnsupportedOperationException}.
     *
     * @param unit the unit
     * @return {@code true} if the unit is immovable, {@code false} otherwise
     * @throws UnsupportedOperationException if the implementation keeps no immovable units
     */
    default boolean isImmovable(@NotNull Unit unit) {
        throw Exceptions.newUnsupportedOperationException("The movement system {0} keeps no immovable units.", this);
    }

    /**
     * Sets whether a unit holds its position. Making a unit immovable stops it where it is; it stays immovable until it gets a destination
     * ({@link #setDestination}, {@link #setTargetUnit}) or is set movable.
     * <p>
     * The default throws {@link UnsupportedOperationException}.
     *
     * @param unit      the unit
     * @param immovable whether the unit holds its position
     * @throws UnsupportedOperationException if the implementation keeps no immovable units
     */
    default void setImmovable(@NotNull Unit unit, boolean immovable) {
        throw Exceptions.newUnsupportedOperationException("The movement system {0} keeps no immovable units.", this);
    }

    /**
     * Recalculates the speed, acceleration and turn rate of a unit after its type or its stat modifiers changed. A movement whose speed comes
     * from the unit's walking animation runs that program to measure it.
     *
     * @param unit the unit
     */
    void recalculateSpeed(@NotNull Unit unit);
}

package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves units: destinations, target following, stopping, turning and the speed of a unit. Orders and other systems ask it to move a unit; it
 * asks the path finding and collision systems how.
 * <p>
 * Units are the entities of the unit pool ({@link Unit#KIND}), of the mod's subclass if it sets one. Positions are world units. The motion of the
 * units is the motion state ({@link MotionState}) the implementation declares as unit columns; other systems and the client read it there.
 * <p>
 * The motion step of a tick is the system's own tick phase, which the mod lists where units move; no other system advances a unit's motion.
 * <p>
 * Determinism contract: the motion step runs once per unit and running tick, in pool order, and draws random values only from the game
 * generator with the sources the implementation documents. The operations of the interface change only the moved unit's movement state and
 * allocate nothing; only {@link #recalculateSpeed} may run an animation program, within the run budget of the animation system, and draw what
 * that program draws.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 */
public interface MovementSystem extends GameSystem {
    /**
     * The key of the movement system.
     */
    @NotNull SystemKey<MovementSystem> KEY = SystemKey.of("movement", MovementSystem.class);

    /**
     * @return the motion state of the units, with this system's direction resolution, or {@code null} if the system keeps its own motion model
     */
    @Nullable MotionState getMotionState();

    /**
     * Returns the engine motion state of the units, for a part that works only with it, such as the standard behaviors.
     *
     * @return the motion state of the units
     * @throws IllegalStateException if the system keeps its own motion model
     */
    default @NotNull MotionState requireMotionState() {
        MotionState motion = this.getMotionState();

        if (motion == null) {
            throw Exceptions.newIllegalStateException("The movement system {0} keeps its own motion model.", this);
        }

        return motion;
    }


    /**
     * Puts a unit at a position at once, without a motion step: its position, its place in the spatial index and its exact position in the
     * motion state change together. Every system that sets the position of a unit in the game uses it, such as a collision push or an
     * animation step. The destination, the speed and the heading stay.
     *
     * @param unit the unit in the game
     * @param x    the x coordinate in world units
     * @param y    the y coordinate in world units
     */
    void place(@NotNull Unit unit, int x, int y);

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
     * Checks whether a unit stands at its destination.
     *
     * @param unit the unit
     * @return {@code true} if the unit reached its destination and does not move, {@code false} otherwise
     */
    boolean isAtDestination(@NotNull Unit unit);

    /**
     * Recalculates the speed, acceleration and turn rate of a unit after its type or its stat modifiers changed. A movement whose speed comes
     * from the unit's walking animation runs that program to measure it.
     *
     * @param unit the unit
     */
    void recalculateSpeed(@NotNull Unit unit);
}

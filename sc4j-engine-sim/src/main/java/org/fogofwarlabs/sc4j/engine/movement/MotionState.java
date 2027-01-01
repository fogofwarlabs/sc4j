package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.column.*;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the motion state of the entities of one pool that a {@link MotionModel} moves: the motion profile, the movement control
 * ({@link MovementControl}) and flags ({@link MovementFlags}), the heading and the directions ({@link Direction}), the turn rate, the speeds,
 * the acceleration, the velocity, the exact position, the destination, the waypoint, the direction target and whether pushing moves the
 * entity. The values are columns of the pool that the owning system declares ({@link #declareColumns}); the pool resets them when a pool slot is
 * allocated and hashes and snapshots them with the pool.
 * <p>
 * Speeds, accelerations, exact positions and velocity components are fixed-point values with {@link FixedPointUtils#FRACTION_BITS} fraction
 * bits; map positions are world units; directions are steps of the resolution of the motion model ({@link #getDirectionResolution()}). Reads
 * and writes allocate nothing.
 * <p>
 * The setters are internal to the engine: a game changes motion through the change methods of the owning system.
 */
public final class MotionState {
    private static final @NotNull ColumnKey<IntColumn> MOTION_PROFILE = ColumnKey.ofInt("motion.motion-profile", TypeRegistry.NO_INDEX,
                                                                                        ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<ByteColumn> MOVEMENT_CONTROL = ColumnKey.ofByte("motion.movement-control", (byte) 0,
                                                                                            ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_FLAGS = ColumnKey.ofInt("motion.movement-flags", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> HEADING = ColumnKey.ofInt("motion.heading", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> TARGET_HEADING = ColumnKey.ofInt("motion.target-heading", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_DIRECTION = ColumnKey.ofInt("motion.movement-direction", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> DESIRED_MOVEMENT_DIRECTION = ColumnKey.ofInt("motion.desired-movement-direction", 0,
                                                                                                    ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> TOP_SPEED = ColumnKey.ofInt("motion.top-speed", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> CURRENT_SPEED = ColumnKey.ofInt("motion.current-speed", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> NEXT_SPEED = ColumnKey.ofInt("motion.next-speed", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> ACCELERATION = ColumnKey.ofInt("motion.acceleration", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> TURN_RATE = ColumnKey.ofInt("motion.turn-rate", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> VELOCITY_X = ColumnKey.ofInt("motion.velocity-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> VELOCITY_Y = ColumnKey.ofInt("motion.velocity-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> FIXED_POSITION_X = ColumnKey.ofInt("motion.fixed-position-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> FIXED_POSITION_Y = ColumnKey.ofInt("motion.fixed-position-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_DESTINATION_X = ColumnKey.ofInt("motion.destination-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_DESTINATION_Y = ColumnKey.ofInt("motion.destination-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_WAYPOINT_X = ColumnKey.ofInt("motion.waypoint-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MOVEMENT_WAYPOINT_Y = ColumnKey.ofInt("motion.waypoint-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> DIRECTION_TARGET_X = ColumnKey.ofInt("motion.direction-target-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> DIRECTION_TARGET_Y = ColumnKey.ofInt("motion.direction-target-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<BooleanColumn> IMMOVABLE = ColumnKey.ofBoolean("motion.immovable", false, ColumnReset.ON_ALLOCATE);

    /**
     * The motion columns in declaration order.
     */
    private static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            MOTION_PROFILE, MOVEMENT_CONTROL, MOVEMENT_FLAGS,
            HEADING, TARGET_HEADING, MOVEMENT_DIRECTION, DESIRED_MOVEMENT_DIRECTION,
            TOP_SPEED, CURRENT_SPEED, NEXT_SPEED, ACCELERATION, TURN_RATE,
            VELOCITY_X, VELOCITY_Y, FIXED_POSITION_X, FIXED_POSITION_Y,
            MOVEMENT_DESTINATION_X, MOVEMENT_DESTINATION_Y, MOVEMENT_WAYPOINT_X, MOVEMENT_WAYPOINT_Y, DIRECTION_TARGET_X, DIRECTION_TARGET_Y,
            IMMOVABLE
    );

    /**
     * The movement controls by their position, which the movement control column stores.
     */
    private static final @NotNull MovementControl @NotNull [] CONTROLS = MovementControl.values();

    /**
     * Declares the motion columns for an entity kind.
     *
     * @param registrar receives the columns
     * @param kind      the entity kind whose entities move
     */
    public static void declareColumns(@NotNull ColumnRegistrar registrar, @NotNull EntityKind<?> kind) {
        for (ColumnKey<?> key : COLUMNS) {
            registrar.addColumn(kind, key);
        }
    }

    private final @NotNull TypeRegistry<MotionProfile> motionProfiles;
    private final @NotNull DirectionResolution directions;

    private final @NotNull IntColumn motionProfile;
    private final @NotNull ByteColumn movementControl;
    private final @NotNull IntColumn movementFlags;

    private final @NotNull IntColumn heading;
    private final @NotNull IntColumn targetHeading;
    private final @NotNull IntColumn movementDirection;
    private final @NotNull IntColumn desiredMovementDirection;
    private final @NotNull IntColumn turnRate;

    private final @NotNull IntColumn topSpeed;
    private final @NotNull IntColumn currentSpeed;
    private final @NotNull IntColumn nextSpeed;
    private final @NotNull IntColumn acceleration;

    private final @NotNull IntColumn velocityX;
    private final @NotNull IntColumn velocityY;

    private final @NotNull IntColumn fixedPositionX;
    private final @NotNull IntColumn fixedPositionY;

    private final @NotNull IntColumn movementDestinationX;
    private final @NotNull IntColumn movementDestinationY;
    private final @NotNull IntColumn movementWaypointX;
    private final @NotNull IntColumn movementWaypointY;
    private final @NotNull IntColumn directionTargetX;
    private final @NotNull IntColumn directionTargetY;

    private final @NotNull BooleanColumn immovable;

    /**
     * Creates a {@link MotionState} instance over the motion columns of a pool ({@link #declareColumns}).
     *
     * @param pool           the pool whose kind declares the motion columns
     * @param motionProfiles the motion profile registry of the game's content
     * @param directions     the direction resolution of the motion model that moves the entities
     * @throws IllegalArgumentException if the pool has no motion columns
     */
    public MotionState(@NotNull EntityPool<?> pool, @NotNull TypeRegistry<MotionProfile> motionProfiles, @NotNull DirectionResolution directions) {
        this.motionProfiles = motionProfiles;
        this.directions     = directions;

        this.motionProfile   = pool.getColumn(MOTION_PROFILE);
        this.movementControl = pool.getColumn(MOVEMENT_CONTROL);
        this.movementFlags   = pool.getColumn(MOVEMENT_FLAGS);

        this.heading                  = pool.getColumn(HEADING);
        this.targetHeading            = pool.getColumn(TARGET_HEADING);
        this.movementDirection        = pool.getColumn(MOVEMENT_DIRECTION);
        this.desiredMovementDirection = pool.getColumn(DESIRED_MOVEMENT_DIRECTION);
        this.turnRate                 = pool.getColumn(TURN_RATE);

        this.topSpeed     = pool.getColumn(TOP_SPEED);
        this.currentSpeed = pool.getColumn(CURRENT_SPEED);
        this.nextSpeed    = pool.getColumn(NEXT_SPEED);
        this.acceleration = pool.getColumn(ACCELERATION);

        this.velocityX = pool.getColumn(VELOCITY_X);
        this.velocityY = pool.getColumn(VELOCITY_Y);

        this.fixedPositionX = pool.getColumn(FIXED_POSITION_X);
        this.fixedPositionY = pool.getColumn(FIXED_POSITION_Y);

        this.movementDestinationX = pool.getColumn(MOVEMENT_DESTINATION_X);
        this.movementDestinationY = pool.getColumn(MOVEMENT_DESTINATION_Y);
        this.movementWaypointX    = pool.getColumn(MOVEMENT_WAYPOINT_X);
        this.movementWaypointY    = pool.getColumn(MOVEMENT_WAYPOINT_Y);
        this.directionTargetX     = pool.getColumn(DIRECTION_TARGET_X);
        this.directionTargetY     = pool.getColumn(DIRECTION_TARGET_Y);

        this.immovable = pool.getColumn(IMMOVABLE);
    }

    /**
     * @return the direction resolution of the motion model that moves the entities
     */
    public @NotNull DirectionResolution getDirectionResolution() {
        return this.directions;
    }

    /**
     * Returns the motion profile of an entity.
     *
     * @param entity the entity of the pool
     * @return the motion profile that drives the entity's motion, or {@code null} for none
     */
    public @Nullable MotionProfile findMotionProfile(@NotNull Entity entity) {
        return this.motionProfiles.resolve(this.motionProfile.get(entity.getIndex()));
    }

    /**
     * Returns the index of the motion profile of an entity in the motion profile registry, the row of the motion profile tables.
     *
     * @param entity the entity of the pool
     * @return the index, {@link TypeRegistry#NO_INDEX} for none
     */
    public int getMotionProfileIndex(@NotNull Entity entity) {
        return this.motionProfile.get(entity.getIndex());
    }

    /**
     * Sets the motion profile of an entity.
     *
     * @param entity        the entity of the pool
     * @param motionProfile the motion profile, registered in the game content, or {@code null} for none
     * @throws IllegalArgumentException if the motion profile is not registered
     */
    @ApiStatus.Internal
    public void setMotionProfile(@NotNull Entity entity, @Nullable MotionProfile motionProfile) {
        this.motionProfile.set(entity.getIndex(), this.motionProfiles.requireIndex(motionProfile));
    }

    /**
     * Returns the movement control of an entity.
     *
     * @param entity the entity of the pool
     * @return what controls the speed of the entity
     */
    public @NotNull MovementControl getMovementControl(@NotNull Entity entity) {
        return CONTROLS[this.movementControl.get(entity.getIndex())];
    }

    /**
     * Sets the movement control of an entity.
     *
     * @param entity          the entity of the pool
     * @param movementControl what controls the speed of the entity
     */
    @ApiStatus.Internal
    public void setMovementControl(@NotNull Entity entity, @NotNull MovementControl movementControl) {
        this.movementControl.set(entity.getIndex(), (byte) movementControl.ordinal());
    }

    /**
     * Returns the movement flags of an entity.
     *
     * @param entity the entity of the pool
     * @return the flags
     */
    public @NotNull MovementFlags getMovementFlags(@NotNull Entity entity) {
        return MovementFlags.of(this.movementFlags.get(entity.getIndex()));
    }

    /**
     * Sets the movement flags of an entity.
     *
     * @param entity        the entity of the pool
     * @param movementFlags the flags
     */
    @ApiStatus.Internal
    public void setMovementFlags(@NotNull Entity entity, @NotNull MovementFlags movementFlags) {
        this.movementFlags.set(entity.getIndex(), movementFlags.getBits());
    }

    /**
     * Returns the direction the entity faces.
     *
     * @param entity the entity of the pool
     * @return the direction
     */
    public @NotNull Direction getHeading(@NotNull Entity entity) {
        return this.directions.get(this.heading.get(entity.getIndex()));
    }

    /**
     * Sets the direction the entity faces.
     *
     * @param entity    the entity of the pool
     * @param direction the direction, of the resolution of this state
     */
    @ApiStatus.Internal
    public void setHeading(@NotNull Entity entity, @NotNull Direction direction) {
        this.heading.set(entity.getIndex(), direction.getStep());
    }

    int getHeadingStep(@NotNull Entity entity) {
        return this.heading.get(entity.getIndex());
    }

    void setHeadingStep(@NotNull Entity entity, int step) {
        this.heading.set(entity.getIndex(), step);
    }

    /**
     * Returns the direction the entity turns its movement toward, the movement direction of its last step.
     *
     * @param entity the entity of the pool
     * @return the direction
     */
    public @NotNull Direction getTargetHeading(@NotNull Entity entity) {
        return this.directions.get(this.targetHeading.get(entity.getIndex()));
    }

    /**
     * Sets the direction the entity turns its movement toward, the movement direction of its last step.
     *
     * @param entity    the entity of the pool
     * @param direction the direction, of the resolution of this state
     */
    @ApiStatus.Internal
    public void setTargetHeading(@NotNull Entity entity, @NotNull Direction direction) {
        this.targetHeading.set(entity.getIndex(), direction.getStep());
    }

    int getTargetHeadingStep(@NotNull Entity entity) {
        return this.targetHeading.get(entity.getIndex());
    }

    void setTargetHeadingStep(@NotNull Entity entity, int step) {
        this.targetHeading.set(entity.getIndex(), step);
    }

    /**
     * Returns the direction the entity moves in.
     *
     * @param entity the entity of the pool
     * @return the direction
     */
    public @NotNull Direction getMovementDirection(@NotNull Entity entity) {
        return this.directions.get(this.movementDirection.get(entity.getIndex()));
    }

    /**
     * Sets the direction the entity moves in.
     *
     * @param entity    the entity of the pool
     * @param direction the direction, of the resolution of this state
     */
    @ApiStatus.Internal
    public void setMovementDirection(@NotNull Entity entity, @NotNull Direction direction) {
        this.movementDirection.set(entity.getIndex(), direction.getStep());
    }

    int getMovementDirectionStep(@NotNull Entity entity) {
        return this.movementDirection.get(entity.getIndex());
    }

    void setMovementDirectionStep(@NotNull Entity entity, int step) {
        this.movementDirection.set(entity.getIndex(), step);
    }

    /**
     * Returns the direction toward the waypoint or the direction target.
     *
     * @param entity the entity of the pool
     * @return the direction
     */
    public @NotNull Direction getDesiredMovementDirection(@NotNull Entity entity) {
        return this.directions.get(this.desiredMovementDirection.get(entity.getIndex()));
    }

    /**
     * Sets the direction toward the waypoint or the direction target.
     *
     * @param entity    the entity of the pool
     * @param direction the direction, of the resolution of this state
     */
    @ApiStatus.Internal
    public void setDesiredMovementDirection(@NotNull Entity entity, @NotNull Direction direction) {
        this.desiredMovementDirection.set(entity.getIndex(), direction.getStep());
    }

    int getDesiredMovementDirectionStep(@NotNull Entity entity) {
        return this.desiredMovementDirection.get(entity.getIndex());
    }

    void setDesiredMovementDirectionStep(@NotNull Entity entity, int step) {
        this.desiredMovementDirection.set(entity.getIndex(), step);
    }

    /**
     * Returns the speed an entity accelerates up to.
     *
     * @param entity the entity of the pool
     * @return the speed the entity accelerates up to, fixed-point
     */
    public int getTopSpeed(@NotNull Entity entity) {
        return this.topSpeed.get(entity.getIndex());
    }

    /**
     * Sets the speed an entity accelerates up to.
     *
     * @param entity the entity of the pool
     * @param value  the speed the entity accelerates up to, fixed-point
     */
    @ApiStatus.Internal
    public void setTopSpeed(@NotNull Entity entity, int value) {
        this.topSpeed.set(entity.getIndex(), value);
    }

    /**
     * Returns the speed of the current motion step of an entity.
     *
     * @param entity the entity of the pool
     * @return the speed of the current motion step, fixed-point
     */
    public int getCurrentSpeed(@NotNull Entity entity) {
        return this.currentSpeed.get(entity.getIndex());
    }

    /**
     * Sets the speed of the current motion step of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the speed of the current motion step, fixed-point
     */
    @ApiStatus.Internal
    public void setCurrentSpeed(@NotNull Entity entity, int value) {
        this.currentSpeed.set(entity.getIndex(), value);
    }

    /**
     * Returns the speed the next motion step of an entity accelerates from.
     *
     * @param entity the entity of the pool
     * @return the speed the next motion step accelerates from, fixed-point
     */
    public int getNextSpeed(@NotNull Entity entity) {
        return this.nextSpeed.get(entity.getIndex());
    }

    /**
     * Sets the speed the next motion step of an entity accelerates from.
     *
     * @param entity the entity of the pool
     * @param value  the speed the next motion step accelerates from, fixed-point
     */
    @ApiStatus.Internal
    public void setNextSpeed(@NotNull Entity entity, int value) {
        this.nextSpeed.set(entity.getIndex(), value);
    }

    /**
     * Returns the change of speed per tick of an entity.
     *
     * @param entity the entity of the pool
     * @return the change of speed per tick, fixed-point
     */
    public int getAcceleration(@NotNull Entity entity) {
        return this.acceleration.get(entity.getIndex());
    }

    /**
     * Sets the change of speed per tick of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the change of speed per tick, fixed-point
     */
    @ApiStatus.Internal
    public void setAcceleration(@NotNull Entity entity, int value) {
        this.acceleration.set(entity.getIndex(), value);
    }

    /**
     * Returns the largest turn per tick in direction steps of an entity.
     *
     * @param entity the entity of the pool
     * @return the largest turn per tick in direction steps
     */
    public int getTurnRate(@NotNull Entity entity) {
        return this.turnRate.get(entity.getIndex());
    }

    /**
     * Sets the largest turn per tick in direction steps of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the largest turn per tick in direction steps
     */
    @ApiStatus.Internal
    public void setTurnRate(@NotNull Entity entity, int value) {
        this.turnRate.set(entity.getIndex(), value);
    }

    /**
     * Returns the horizontal component of the velocity of an entity.
     *
     * @param entity the entity of the pool
     * @return the horizontal component of the velocity, fixed-point
     */
    public int getVelocityX(@NotNull Entity entity) {
        return this.velocityX.get(entity.getIndex());
    }

    /**
     * Sets the horizontal component of the velocity of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the horizontal component of the velocity, fixed-point
     */
    @ApiStatus.Internal
    public void setVelocityX(@NotNull Entity entity, int value) {
        this.velocityX.set(entity.getIndex(), value);
    }

    /**
     * Returns the vertical component of the velocity of an entity.
     *
     * @param entity the entity of the pool
     * @return the vertical component of the velocity, fixed-point
     */
    public int getVelocityY(@NotNull Entity entity) {
        return this.velocityY.get(entity.getIndex());
    }

    /**
     * Sets the vertical component of the velocity of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the vertical component of the velocity, fixed-point
     */
    @ApiStatus.Internal
    public void setVelocityY(@NotNull Entity entity, int value) {
        this.velocityY.set(entity.getIndex(), value);
    }

    /**
     * Returns the exact horizontal position of an entity.
     *
     * @param entity the entity of the pool
     * @return the exact horizontal position, fixed-point
     */
    public int getFixedPositionX(@NotNull Entity entity) {
        return this.fixedPositionX.get(entity.getIndex());
    }

    /**
     * Sets the exact horizontal position of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the exact horizontal position, fixed-point
     */
    @ApiStatus.Internal
    public void setFixedPositionX(@NotNull Entity entity, int value) {
        this.fixedPositionX.set(entity.getIndex(), value);
    }

    /**
     * Returns the exact vertical position of an entity.
     *
     * @param entity the entity of the pool
     * @return the exact vertical position, fixed-point
     */
    public int getFixedPositionY(@NotNull Entity entity) {
        return this.fixedPositionY.get(entity.getIndex());
    }

    /**
     * Sets the exact vertical position of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the exact vertical position, fixed-point
     */
    @ApiStatus.Internal
    public void setFixedPositionY(@NotNull Entity entity, int value) {
        this.fixedPositionY.set(entity.getIndex(), value);
    }

    /**
     * Returns the horizontal map position of the destination of an entity.
     *
     * @param entity the entity of the pool
     * @return the horizontal map position of the destination
     */
    public int getMovementDestinationX(@NotNull Entity entity) {
        return this.movementDestinationX.get(entity.getIndex());
    }

    /**
     * Sets the horizontal map position of the destination of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the horizontal map position of the destination
     */
    @ApiStatus.Internal
    public void setMovementDestinationX(@NotNull Entity entity, int value) {
        this.movementDestinationX.set(entity.getIndex(), value);
    }

    /**
     * Returns the vertical map position of the destination of an entity.
     *
     * @param entity the entity of the pool
     * @return the vertical map position of the destination
     */
    public int getMovementDestinationY(@NotNull Entity entity) {
        return this.movementDestinationY.get(entity.getIndex());
    }

    /**
     * Sets the vertical map position of the destination of an entity.
     *
     * @param entity the entity of the pool
     * @param value  the vertical map position of the destination
     */
    @ApiStatus.Internal
    public void setMovementDestinationY(@NotNull Entity entity, int value) {
        this.movementDestinationY.set(entity.getIndex(), value);
    }

    /**
     * Returns the horizontal map position of the waypoint an entity heads to.
     *
     * @param entity the entity of the pool
     * @return the horizontal map position of the waypoint the entity heads to
     */
    public int getMovementWaypointX(@NotNull Entity entity) {
        return this.movementWaypointX.get(entity.getIndex());
    }

    /**
     * Sets the horizontal map position of the waypoint an entity heads to.
     *
     * @param entity the entity of the pool
     * @param value  the horizontal map position of the waypoint the entity heads to
     */
    @ApiStatus.Internal
    public void setMovementWaypointX(@NotNull Entity entity, int value) {
        this.movementWaypointX.set(entity.getIndex(), value);
    }

    /**
     * Returns the vertical map position of the waypoint an entity heads to.
     *
     * @param entity the entity of the pool
     * @return the vertical map position of the waypoint the entity heads to
     */
    public int getMovementWaypointY(@NotNull Entity entity) {
        return this.movementWaypointY.get(entity.getIndex());
    }

    /**
     * Sets the vertical map position of the waypoint an entity heads to.
     *
     * @param entity the entity of the pool
     * @param value  the vertical map position of the waypoint the entity heads to
     */
    @ApiStatus.Internal
    public void setMovementWaypointY(@NotNull Entity entity, int value) {
        this.movementWaypointY.set(entity.getIndex(), value);
    }

    /**
     * Returns the horizontal map position an entity faces while it stands on its waypoint.
     *
     * @param entity the entity of the pool
     * @return the horizontal map position the entity faces while it stands on its waypoint
     */
    public int getDirectionTargetX(@NotNull Entity entity) {
        return this.directionTargetX.get(entity.getIndex());
    }

    /**
     * Sets the horizontal map position an entity faces while it stands on its waypoint.
     *
     * @param entity the entity of the pool
     * @param value  the horizontal map position the entity faces while it stands on its waypoint
     */
    @ApiStatus.Internal
    public void setDirectionTargetX(@NotNull Entity entity, int value) {
        this.directionTargetX.set(entity.getIndex(), value);
    }

    /**
     * Returns the vertical map position an entity faces while it stands on its waypoint.
     *
     * @param entity the entity of the pool
     * @return the vertical map position the entity faces while it stands on its waypoint
     */
    public int getDirectionTargetY(@NotNull Entity entity) {
        return this.directionTargetY.get(entity.getIndex());
    }

    /**
     * Sets the vertical map position an entity faces while it stands on its waypoint.
     *
     * @param entity the entity of the pool
     * @param value  the vertical map position the entity faces while it stands on its waypoint
     */
    @ApiStatus.Internal
    public void setDirectionTargetY(@NotNull Entity entity, int value) {
        this.directionTargetY.set(entity.getIndex(), value);
    }

    /**
     * Checks whether pushing leaves an entity in place.
     *
     * @param entity the entity of the pool
     * @return {@code true} if pushing does not move the entity until it moves again by itself, {@code false} otherwise
     */
    public boolean isImmovable(@NotNull Entity entity) {
        return this.immovable.get(entity.getIndex());
    }

    /**
     * Sets whether pushing leaves an entity in place.
     *
     * @param entity    the entity of the pool
     * @param immovable whether pushing does not move the entity until it moves again by itself
     */
    @ApiStatus.Internal
    public void setImmovable(@NotNull Entity entity, boolean immovable) {
        this.immovable.set(entity.getIndex(), immovable);
    }
}

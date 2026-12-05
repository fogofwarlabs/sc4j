package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves the units of the game's unit pool by a motion model ({@link MotionModel}) the mod declares: the engine default {@link MovementSystem}. A
 * mod registers it under {@link MovementSystem#KEY} and lists it as a tick phase; it reads the motion profile values from the game's motion
 * profile table ({@link TableMotionProfileSource}).
 * {@snippet :
 * MotionModel motionModel = new MotionModel.Builder(64).build();
 *
 * builder.useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(motionModel))
 *        .addTickPhase(MovementSystem.KEY);
 *}
 * <p>
 * The system declares the motion columns of the units ({@link MotionState}) and the column of the unit each unit follows. It hears the unit
 * lifecycle ({@link UnitLifecycleListener}): a spawned unit gets the motion profile of its type ({@link UnitProperties#MOTION_PROFILE}), stands at
 * its position with its destination, waypoint and direction target there, and gets its speed ({@link #recalculateSpeed}); a unit that changes
 * type gets the new type's motion profile and speed; a unit that is removed or changes owner stops ({@link #stop}).
 * <p>
 * A unit moves straight to its destination unless the game's path finding system gives it a waypoint: the waypoint and the direction target are
 * the destination (the default path finding, {@link org.fogofwarlabs.sc4j.engine.path.StraightLinePathfinding}, gives none). With the path
 * finding system ({@link PathfindingSystem#KEY}) a unit on a movement layer with pathing ({@link UnitLayerRules#hasPathing}) follows its path: before
 * each motion step away from its destination the unit's path is brought up to date ({@link PathfindingSystem#updatePath}) and its waypoint and
 * direction target become the path's current waypoint ({@link PathfindingSystem#getWaypoint}); the unit heads through a waypoint short of its
 * destination without braking ({@link MovementFlag#MOVING}) and brakes for its destination. A ground unit whose destination cannot be reached stops
 * where it is ({@link #stop}). Units on a layer without pathing move straight.
 * <p>
 * The motion step of a tick follows a followed unit's position while it lives, follows the path, calculates the prospective step and commits it:
 * the target heading becomes the movement direction, the movement flags and the position those of the step, the speed it accelerates from its
 * current speed; then the unit turns, and a moved unit is relocated in the game's spatial index (moving units must be indexed there). A unit
 * stops at its destination by the motion model's rules. A unit put elsewhere between its steps is put there with {@link #place}.
 * <p>
 * Determinism contract: the motion step runs once per running tick for every unit of the pool in slot order, draws no random value and
 * allocates nothing; the path updates run in that order too. The operations change only the given unit and its path and allocate nothing. The
 * motion state and the followed units are columns of the unit pool, part of its hash and snapshot; the paths are part of the path finding
 * system's.
 */
public final class StandardMovementSystem implements MovementSystem, UnitLifecycleListener, TickPhase {
    /**
     * The unit column of the unit each unit follows, none for a unit that does not follow.
     */
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> TARGET_UNIT = EntityRefColumn.key("movement.target-unit", Unit.KIND,
                                                                                                     ColumnReset.ON_ALLOCATE);
    /**
     * The distance in world units of the direction target {@link #turnTo} sets ahead of a unit.
     */
    private static final int TURN_TARGET_DISTANCE = 256;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard movement system is not attached.");
        }

        return value;
    }

    private final @NotNull MotionModel motionModel;

    private final @NotNull StandardMotionStep step;
    private final @NotNull MutablePoint waypoint;

    private @Nullable EntityPool<Unit> units;
    private @Nullable MotionState motion;
    private @Nullable EntityRefColumn<Unit> targetUnits;

    private @Nullable GameContent content;
    private @Nullable ContentRules rules;
    private @Nullable StatQuery<UnitType> statQuery;
    private @Nullable UnitLayerRules layerRules;
    private @Nullable MotionProfileSource properties;

    private @Nullable SpatialIndex spatialIndex;
    private @Nullable PathfindingSystem pathfinding;

    /**
     * Creates a {@link StandardMovementSystem} instance; it moves nothing until it is attached.
     *
     * @param motionModel the motion model that moves the units
     */
    public StandardMovementSystem(@NotNull MotionModel motionModel) {
        this.motionModel = motionModel;

        this.step     = new StandardMotionStep();
        this.waypoint = new MutablePoint();

        this.units       = null;
        this.motion      = null;
        this.targetUnits = null;

        this.content    = null;
        this.rules      = null;
        this.statQuery  = null;
        this.layerRules = null;
        this.properties = null;

        this.spatialIndex = null;
        this.pathfinding  = null;
    }

    /**
     * @return the motion state of the units
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull MotionState getMotionState() {
        return requireAttached(this.motion);
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the motion columns of the units and the column of the followed unit.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        MotionState.declareColumns(registrar, Unit.KIND);
        registrar.addColumn(Unit.KIND, TARGET_UNIT);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit pool with its motion state and followed-unit column, the motion profile table, the path finding system and the spatial
     * index.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        GameContent gameContent = game.getContent();

        this.units       = game.getPool(Unit.KIND);
        this.motion      = new MotionState(this.units, gameContent.getDefinition().getTypes(MotionProfile.KIND),
                                           this.motionModel.getDirectionResolution());
        this.targetUnits = this.units.getColumn(TARGET_UNIT);

        this.content    = gameContent;
        this.rules      = gameContent.getDefinition().getRules();
        this.statQuery  = new StatQuery<>(game);
        this.layerRules = new UnitLayerRules(gameContent);
        this.properties = new TableMotionProfileSource(gameContent.getTable(MotionProfile.KIND));

        this.spatialIndex = game.getSystem(SpatialIndex.KEY);
        this.pathfinding  = game.getSystem(PathfindingSystem.KEY);
    }

    /**
     * Puts a unit at a position at once, without a motion step: its position, its place in the spatial index and its exact position in the
     * motion state change together. Every system that sets the position of a unit in the game uses it, such as a collision push or an
     * animation step. The destination, the speed and the heading stay.
     *
     * @param unit the unit in the game
     * @param x    the x coordinate in world units
     * @param y    the y coordinate in world units
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void place(@NotNull Unit unit, int x, int y) {
        MotionState state = requireAttached(this.motion);
        int changeX = x - unit.getPositionX();
        int changeY = y - unit.getPositionY();

        unit.setPosition(x, y);
        state.setFixedPositionX(unit, x << FixedPointUtils.FRACTION_BITS);
        state.setFixedPositionY(unit, y << FixedPointUtils.FRACTION_BITS);

        requireAttached(this.spatialIndex).relocate(unit, changeX, changeY);
    }

    /**
     * Sets the point a unit moves to; the motion starts in its next update.
     * <p>
     * The unit stops following, the destination, the waypoint and the direction target become the point, the ordered flag is set, the braking
     * flag cleared and the unit is no longer immovable.
     *
     * @param unit the unit
     * @param x    the x coordinate of the destination
     * @param y    the y coordinate of the destination
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setDestination(@NotNull Unit unit, int x, int y) {
        requireAttached(this.targetUnits).set(unit.getIndex(), null);

        this.moveTo(unit, x, y);
    }

    /**
     * Makes a unit follow another unit: the destination follows the target's position in each update.
     *
     * @param unit       the unit
     * @param targetUnit the unit to follow
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setTargetUnit(@NotNull Unit unit, @NotNull Unit targetUnit) {
        requireAttached(this.targetUnits).set(unit.getIndex(), targetUnit);

        this.moveTo(unit, targetUnit.getPositionX(), targetUnit.getPositionY());
    }

    /**
     * Stops a unit where it is: the destination becomes its position and its speed becomes {@code 0}.
     * <p>
     * The unit stops following, its waypoint becomes its position, its next speed becomes {@code 0} too, it neither accelerates nor brakes nor
     * heads through a path waypoint, and its path is released.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void stop(@NotNull Unit unit) {
        MotionState state = requireAttached(this.motion);
        MovementFlags flags = state.getMovementFlags(unit);

        requireAttached(this.targetUnits).set(unit.getIndex(), null);

        state.setMovementDestinationX(unit, unit.getPositionX());
        state.setMovementDestinationY(unit, unit.getPositionY());
        state.setMovementWaypointX(unit, unit.getPositionX());
        state.setMovementWaypointY(unit, unit.getPositionY());
        state.setMovementFlags(unit, flags.without(MovementFlag.ACCELERATING).without(MovementFlag.BRAKING).without(MovementFlag.MOVING));
        state.setNextSpeed(unit, 0);
        this.motionModel.setSpeed(state, unit, 0);

        requireAttached(this.pathfinding).releasePath(unit);
    }

    /**
     * Turns a unit towards a direction without moving it.
     * <p>
     * The direction becomes the target heading and the direction target a point ahead of the unit in that direction; the unit turns at its turn
     * rate while it stands on its waypoint.
     *
     * @param unit      the unit
     * @param direction the direction, of the resolution of the motion state ({@link MotionState#getDirectionResolution()})
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void turnTo(@NotNull Unit unit, @NotNull Direction direction) {
        MotionState state = requireAttached(this.motion);
        int step = direction.getStep();

        state.setTargetHeading(unit, direction);
        state.setDirectionTargetX(unit, unit.getPositionX() + this.motionModel.getVectorX(step, TURN_TARGET_DISTANCE));
        state.setDirectionTargetY(unit, unit.getPositionY() + this.motionModel.getVectorY(step, TURN_TARGET_DISTANCE));
        state.setMovementFlags(unit, state.getMovementFlags(unit).with(MovementFlag.ORDERED));
    }

    /**
     * Checks whether a unit stands at its destination.
     *
     * @param unit the unit
     * @return {@code true} if the unit reached its destination and does not move, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isAtDestination(@NotNull Unit unit) {
        MotionState state = requireAttached(this.motion);

        return this.motionModel.isAtMovementDestination(state, unit) && state.getCurrentSpeed(unit) == 0;
    }

    /**
     * Recalculates the speed, acceleration and turn rate of a unit after its type or its stat modifiers changed. A movement whose speed comes
     * from the unit's walking animation runs that program to measure it.
     * <p>
     * The standard movement takes the values of the unit's motion profile: the top speed and the acceleration after the owner's
     * {@link Stat#TOP_SPEED} and {@link Stat#ACCELERATION} modifiers, the turn rate as it is. A unit without a motion profile gets {@code 0} for all
     * of them; it runs no animation program.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void recalculateSpeed(@NotNull Unit unit) {
        MotionState state = requireAttached(this.motion);
        MotionProfile motionProfile = state.getMotionProfile(unit);
        int topSpeed = 0;
        int acceleration = 0;
        int turnRate = 0;

        if (motionProfile != null) {
            TypeTable<MotionProfile> motionProfiles = requireAttached(this.content).getTable(MotionProfile.KIND);
            Player owner = unit.getOwner();

            topSpeed     = motionProfiles.get(MotionProperties.TOP_SPEED, motionProfile);
            acceleration = motionProfiles.get(MotionProperties.ACCELERATION, motionProfile);
            turnRate     = motionProfiles.get(MotionProperties.TURN_RATE, motionProfile);

            UnitType type = unit.getType();

            if (owner != null && type != null) {
                ContentRules attachedRules = requireAttached(this.rules);
                StatQuery<UnitType> query = requireAttached(this.statQuery).set(owner, type, type, unit);

                topSpeed     = attachedRules.apply(Stat.TOP_SPEED, query, topSpeed);
                acceleration = attachedRules.apply(Stat.ACCELERATION, query, acceleration);
            }
        }

        state.setTopSpeed(unit, topSpeed);
        state.setAcceleration(unit, acceleration);
        state.setTurnRate(unit, turnRate);
    }

    /**
     * Called when a unit is spawned: it has its owner, type and position and is
     * {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#SPAWNED}; its pool columns hold their reset values.
     * <p>
     * Gives the unit the motion profile of its type, makes it stand at its position and recalculates its speed.
     *
     * @param unit the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onSpawned(@NotNull Unit unit) {
        MotionState state = requireAttached(this.motion);
        int positionX = unit.getPositionX();
        int positionY = unit.getPositionY();

        this.setMotionProfile(unit);

        state.setFixedPositionX(unit, positionX << FixedPointUtils.FRACTION_BITS);
        state.setFixedPositionY(unit, positionY << FixedPointUtils.FRACTION_BITS);
        state.setMovementDestinationX(unit, positionX);
        state.setMovementDestinationY(unit, positionY);
        state.setMovementWaypointX(unit, positionX);
        state.setMovementWaypointY(unit, positionY);
        state.setDirectionTargetX(unit, positionX);
        state.setDirectionTargetY(unit, positionY);

        this.recalculateSpeed(unit);
    }

    /**
     * Called when a unit leaves the game, before its slot is freed: it still has its owner, its type and the lifecycle state it had.
     * <p>
     * Stops the unit.
     *
     * @param unit  the removed unit
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onRemoved(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.stop(unit);
    }

    /**
     * Called when a unit has a new owner: a player of the game, or none ({@link Unit#getOwner()} is {@code null}) for an owner the game has no
     * player for.
     * <p>
     * Stops the unit.
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onOwnerChanged(@NotNull Unit unit, @Nullable Player previousOwner) {
        this.stop(unit);
    }

    /**
     * Called when a unit in the game has a new type, for example one that morphs into another.
     * <p>
     * Gives the unit the motion profile of its new type, none for no type, and recalculates its speed.
     *
     * @param unit         the unit with its new type, or with no type
     * @param previousType the type the unit had before, or {@code null} if it had none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onTypeChanged(@NotNull Unit unit, @Nullable UnitType previousType) {
        this.setMotionProfile(unit);
        this.recalculateSpeed(unit);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Runs the motion step of every unit of the pool in slot order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);
        MotionState state = requireAttached(this.motion);
        MotionProfileSource attachedProperties = requireAttached(this.properties);
        EntityRefColumn<Unit> attachedTargets = requireAttached(this.targetUnits);

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            this.update(state, attachedProperties, attachedTargets, unit);
        }
    }

    private void moveTo(@NotNull Unit unit, int x, int y) {
        MotionState state = requireAttached(this.motion);
        MovementFlags flags = state.getMovementFlags(unit);

        state.setMovementDestinationX(unit, x);
        state.setMovementDestinationY(unit, y);
        state.setMovementWaypointX(unit, x);
        state.setMovementWaypointY(unit, y);
        state.setDirectionTargetX(unit, x);
        state.setDirectionTargetY(unit, y);
        state.setMovementFlags(unit, flags.with(MovementFlag.ORDERED).without(MovementFlag.BRAKING));
        state.setImmovable(unit, false);
    }

    private void update(@NotNull MotionState state, @NotNull MotionProfileSource attachedProperties, @NotNull EntityRefColumn<Unit> targets,
                        @NotNull Unit unit) {
        Unit targetUnit = targets.get(unit.getIndex());

        if (targetUnit != null) {
            state.setMovementDestinationX(unit, targetUnit.getPositionX());
            state.setMovementDestinationY(unit, targetUnit.getPositionY());
            state.setMovementWaypointX(unit, targetUnit.getPositionX());
            state.setMovementWaypointY(unit, targetUnit.getPositionY());
            state.setDirectionTargetX(unit, targetUnit.getPositionX());
            state.setDirectionTargetY(unit, targetUnit.getPositionY());
        }

        if (requireAttached(this.layerRules).hasPathing(unit.getType())) {
            this.followPath(state, unit, requireAttached(this.pathfinding));
        }

        int previousX = unit.getPositionX();
        int previousY = unit.getPositionY();

        this.motionModel.update(this.step, state, unit, attachedProperties);
        this.step.commit(state, unit);
        this.motionModel.updateFacing(state, unit, attachedProperties);

        if (unit.getPositionX() != previousX || unit.getPositionY() != previousY) {
            requireAttached(this.spatialIndex).relocate(unit, unit.getPositionX() - previousX, unit.getPositionY() - previousY);
        }
    }

    /**
     * Brings the path of a ground unit that is away from its destination up to date and heads the unit to the path's current waypoint; a unit
     * whose destination cannot be reached stops.
     */
    private void followPath(@NotNull MotionState state, @NotNull Unit unit, @NotNull PathfindingSystem attachedPathfinding) {
        if (this.motionModel.isAtMovementDestination(state, unit)) {
            return;
        }

        int destinationX = state.getMovementDestinationX(unit);
        int destinationY = state.getMovementDestinationY(unit);

        if (!attachedPathfinding.updatePath(unit, destinationX, destinationY)) {
            this.stop(unit);

            return;
        }

        if (!attachedPathfinding.getWaypoint(unit, this.waypoint)) {
            return;
        }

        int waypointX = this.waypoint.getX();
        int waypointY = this.waypoint.getY();
        boolean shortOfDestination = waypointX != destinationX || waypointY != destinationY;

        state.setMovementWaypointX(unit, waypointX);
        state.setMovementWaypointY(unit, waypointY);
        state.setDirectionTargetX(unit, waypointX);
        state.setDirectionTargetY(unit, waypointY);
        state.setMovementFlags(unit, state.getMovementFlags(unit).with(MovementFlag.MOVING, shortOfDestination));
    }

    /**
     * Gives a unit the motion profile of its type, none for a unit without type.
     */
    private void setMotionProfile(@NotNull Unit unit) {
        UnitType type = unit.getType();
        TypeTable<UnitType> unitTypes = requireAttached(this.content).getTable(UnitType.KIND);

        requireAttached(this.motion).setMotionProfile(unit, type != null ? unitTypes.get(UnitProperties.MOTION_PROFILE, type) : null);
    }
}

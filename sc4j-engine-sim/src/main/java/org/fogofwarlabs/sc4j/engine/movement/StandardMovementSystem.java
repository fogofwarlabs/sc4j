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
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.*;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.path.PathFailedEvent;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves the units of the game's unit pool by a {@link MotionModel}: the engine default {@link MovementSystem}. It reads the motion profile
 * values from the game's motion profile table ({@link TableMotionProfileSource}).
 * {@snippet :
 * MotionModel motionModel = new MotionModel.Builder(64).build();
 *
 * builder.useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(motionModel))
 *        .addTickPhase(MovementSystem.KEY);
 *}
 * <p>
 * The system declares the motion columns of the units ({@link MotionState}) and the column of the unit each unit follows. A spawned unit gets
 * the motion profile of its type ({@link UnitProperties#MOTION_PROFILE}) and its speed ({@link #recalculateSpeed}); a unit that changes type
 * gets the new type's motion profile and speed; a unit that is removed or changes owner stops ({@link #stop}). A unit in the game off the map
 * ({@link Unit#isInWorld()}) does not move: it stops when it leaves the map ({@link UnitEnteredContainerEvent}) and stands at the position it
 * comes back at ({@link UnitExitedContainerEvent}). A unit that follows a unit off the map heads for the position of that unit's outermost
 * container ({@link Unit#findOutermostContainer()}).
 * <p>
 * A unit on a movement layer with pathing ({@link UnitLayerRules#hasPathing}) follows the path of the {@link PathfindingSystem}: before each
 * motion step away from its destination, the path is updated ({@link PathfindingSystem#updatePath}) and the waypoint and direction target become
 * the path's current waypoint ({@link PathfindingSystem#getWaypoint}). The unit heads through a waypoint short of its destination without
 * braking ({@link MovementFlag#MOVING}). A unit whose destination cannot be reached stops, unless a listener of {@link PathFailedEvent} gave it
 * another destination or unit to follow: that unit keeps it, steps toward the waypoint the change set and follows a path from its next motion
 * step. Other units move straight.
 * <p>
 * The motion step of a tick tracks a followed unit's position, follows the path, calculates the step, asks the listeners of
 * {@link UnitSteppingEvent} about it, commits it, turns the unit and relocates a moved unit in the game's spatial index. A step a listener moves
 * reaches the listener's position exactly; a cancelled step keeps the unit's position and exact position.
 * <p>
 * An immovable unit ({@link #isImmovable}) keeps the flag of the motion state ({@link MotionState#isImmovable}); a destination clears it.
 * <p>
 * Determinism contract: the motion step runs once per running tick for every unit of the pool but the units in the game off the map, in pool
 * order, draws no random value and allocates nothing. The operations change only the given unit and its path and allocate nothing. The motion
 * state and the followed units are columns of the unit pool, part of its hash and snapshot.
 */
public class StandardMovementSystem implements MovementSystem, TickPhase {
    /**
     * The unit column of the unit each unit follows, none for a unit that does not follow.
     */
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> TARGET_UNIT = EntityRefColumn.key("movement.target-unit", Unit.KIND,
                                                                                                     ColumnReset.ON_ALLOCATE);
    /**
     * The distance in world units of the direction target {@link #turnTo} and {@link #setHeading} set ahead of a unit.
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

    private @Nullable EventChannel<UnitSteppingEvent> stepping;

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

        this.stepping = null;
    }

    /**
     * @return the motion state of the units
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    @ApiStatus.Internal
    public @NotNull MotionState findMotionState() {
        return requireAttached(this.motion);
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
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
     * Binds the unit pool with its motion state and followed-unit column, the motion profile table, the pathfinding system, the spatial index
     * and the channel of {@link UnitSteppingEvent}, and listens to the unit lifecycle.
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

        EventBus events = game.getEvents();

        this.stepping = events.getChannel(UnitSteppingEvent.TYPE);

        events.addListener(UnitSpawnedEvent.TYPE, this::onUnitSpawned);
        events.addListener(UnitOwnerChangedEvent.TYPE, this::onUnitOwnerChanged);
        events.addListener(UnitTypeChangedEvent.TYPE, this::onUnitTypeChanged);
        events.addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
        events.addListener(UnitEnteredContainerEvent.TYPE, this::onUnitEnteredContainer);
        events.addListener(UnitExitedContainerEvent.TYPE, this::onUnitExitedContainer);
    }

    /**
     * Puts a unit at a position without a motion step: its position, its place in the spatial index and its exact position in the motion state
     * change together. The destination, the speed and the heading stay.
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
     * Moves a unit by an offset together with where it heads: its position as {@link #place} puts it, and its destination, its waypoint and the
     * point it turns towards by the same offset. The speed and the heading stay.
     *
     * @param unit    the unit in the game
     * @param offsetX the horizontal offset in world units
     * @param offsetY the vertical offset in world units
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void translate(@NotNull Unit unit, int offsetX, int offsetY) {
        MotionState state = requireAttached(this.motion);

        this.place(unit, unit.getPositionX() + offsetX, unit.getPositionY() + offsetY);

        state.setMovementDestinationX(unit, state.getMovementDestinationX(unit) + offsetX);
        state.setMovementDestinationY(unit, state.getMovementDestinationY(unit) + offsetY);
        state.setMovementWaypointX(unit, state.getMovementWaypointX(unit) + offsetX);
        state.setMovementWaypointY(unit, state.getMovementWaypointY(unit) + offsetY);
        state.setDirectionTargetX(unit, state.getDirectionTargetX(unit) + offsetX);
        state.setDirectionTargetY(unit, state.getDirectionTargetY(unit) + offsetY);
    }

    /**
     * Sets the point a unit moves to; the motion starts in its next update.
     * <p>
     * The unit stops following, the destination, the waypoint and the direction target become the point, the ordered flag is set, the braking
     * flag is cleared and pushing moves the unit again ({@link MotionState#isImmovable}).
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
     * Turns a unit to a direction at once, without moving it: its heading and its target heading become the direction.
     * <p>
     * The desired movement direction becomes the direction too and the direction target a point ahead of the unit in that direction, as
     * {@link #turnTo} sets it, so a unit that stands on its waypoint keeps facing the direction.
     *
     * @param unit      the unit
     * @param direction the direction, of the resolution of the motion state ({@link MotionState#getDirectionResolution()})
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setHeading(@NotNull Unit unit, @NotNull Direction direction) {
        MotionState state = requireAttached(this.motion);
        int step = direction.getStep();

        state.setHeading(unit, direction);
        state.setTargetHeading(unit, direction);
        state.setDesiredMovementDirection(unit, direction);
        state.setDirectionTargetX(unit, unit.getPositionX() + this.motionModel.getVectorX(step, TURN_TARGET_DISTANCE));
        state.setDirectionTargetY(unit, unit.getPositionY() + this.motionModel.getVectorY(step, TURN_TARGET_DISTANCE));
    }

    /**
     * Sets the speed a unit moves at now; its next motion step accelerates or brakes from it.
     * <p>
     * The current and the next speed become the speed and the velocity follows.
     *
     * @param unit  the unit
     * @param speed the speed in fixed-point world units per tick
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setSpeed(@NotNull Unit unit, int speed) {
        MotionState state = requireAttached(this.motion);

        this.motionModel.setSpeed(state, unit, speed);
        state.setNextSpeed(unit, speed);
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
     * Checks whether a unit holds its position: the collision system does not push it and a building site does not count on it to move away.
     *
     * @param unit the unit
     * @return {@code true} if the unit is immovable, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isImmovable(@NotNull Unit unit) {
        return requireAttached(this.motion).isImmovable(unit);
    }

    /**
     * Sets whether a unit holds its position. Making a unit immovable stops it where it is; it stays immovable until it gets a destination
     * ({@link #setDestination}, {@link #setTargetUnit}) or is set movable.
     * <p>
     * An immovable unit is stopped ({@link #stop}) and given its position as destination ({@link #setDestination}) before it is marked.
     *
     * @param unit      the unit
     * @param immovable whether the unit holds its position
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setImmovable(@NotNull Unit unit, boolean immovable) {
        MotionState state = requireAttached(this.motion);

        if (immovable) {
            this.stop(unit);
            this.setDestination(unit, unit.getPositionX(), unit.getPositionY());
        }

        state.setImmovable(unit, immovable);
    }

    /**
     * Recalculates the speed, acceleration and turn rate of a unit after its type or its stat modifiers changed. A movement whose speed comes
     * from the unit's walking animation runs that program to measure it.
     * <p>
     * Takes the values of the unit's motion profile: the top speed and the acceleration after the owner's {@link Stat#TOP_SPEED} and
     * {@link Stat#ACCELERATION} modifiers, the turn rate as it is. A unit without a motion profile gets {@code 0} for all of them. Runs no
     * animation program.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void recalculateSpeed(@NotNull Unit unit) {
        MotionState state = requireAttached(this.motion);
        MotionProfile motionProfile = state.findMotionProfile(unit);
        int topSpeed = 0;
        int acceleration = 0;
        int turnRate = 0;

        if (motionProfile != null) {
            TypeTable<MotionProfile> motionProfiles = requireAttached(this.content).getTable(MotionProfile.KIND);
            Player owner = unit.findOwner();

            topSpeed     = motionProfiles.get(MotionProperties.TOP_SPEED, motionProfile);
            acceleration = motionProfiles.get(MotionProperties.ACCELERATION, motionProfile);
            turnRate     = motionProfiles.get(MotionProperties.TURN_RATE, motionProfile);

            UnitType type = unit.findType();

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
     * Gives the unit the motion profile of its type, makes it stand at its position and recalculates its speed.
     *
     * @param event the event of the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitSpawned(@NotNull UnitSpawnedEvent event) {
        Unit unit = event.getUnit();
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
     * Stops the unit.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        this.stop(event.getUnit());
    }

    /**
     * Stops the unit.
     *
     * @param event the event of the unit with its new owner
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitOwnerChanged(@NotNull UnitOwnerChangedEvent event) {
        this.stop(event.getUnit());
    }

    /**
     * Gives the unit the motion profile of its new type, none for no type, and recalculates its speed.
     *
     * @param event the event of the unit with its new type
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitTypeChanged(@NotNull UnitTypeChangedEvent event) {
        Unit unit = event.getUnit();

        this.setMotionProfile(unit);
        this.recalculateSpeed(unit);
    }

    /**
     * Stops the unit, which left the map.
     *
     * @param event the event of the unit that left the map
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitEnteredContainer(@NotNull UnitEnteredContainerEvent event) {
        this.stop(event.getUnit());
    }

    /**
     * Makes the unit, which came back onto the map, stand at its position: its exact position becomes its position and it stops.
     *
     * @param event the event of the unit that came back onto the map
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitExitedContainer(@NotNull UnitExitedContainerEvent event) {
        Unit unit = event.getUnit();
        MotionState state = requireAttached(this.motion);

        state.setFixedPositionX(unit, unit.getPositionX() << FixedPointUtils.FRACTION_BITS);
        state.setFixedPositionY(unit, unit.getPositionY() << FixedPointUtils.FRACTION_BITS);

        this.stop(unit);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Runs the motion step of every unit of the pool in pool order, except the units in the game off the map.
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

        for (Unit unit = pool.findFirstUsed(); unit != null; unit = pool.findNextUsed(unit)) {
            if (unit.isInWorld() || !unit.isInGame()) {
                this.update(state, attachedProperties, attachedTargets, unit);
            }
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
            Unit outermost = targetUnit.findOutermostContainer();
            Unit followed = outermost != null ? outermost : targetUnit;

            state.setMovementDestinationX(unit, followed.getPositionX());
            state.setMovementDestinationY(unit, followed.getPositionY());
            state.setMovementWaypointX(unit, followed.getPositionX());
            state.setMovementWaypointY(unit, followed.getPositionY());
            state.setDirectionTargetX(unit, followed.getPositionX());
            state.setDirectionTargetY(unit, followed.getPositionY());
        }

        if (requireAttached(this.layerRules).hasPathing(unit.findType())) {
            this.followPath(state, unit, requireAttached(this.pathfinding));
        }

        int previousX = unit.getPositionX();
        int previousY = unit.getPositionY();

        this.motionModel.update(this.step, state, unit, attachedProperties);
        this.askStep(state, unit);
        this.step.commit(state, unit);
        this.motionModel.updateFacing(state, unit, attachedProperties);

        if (unit.getPositionX() != previousX || unit.getPositionY() != previousY) {
            requireAttached(this.spatialIndex).relocate(unit, unit.getPositionX() - previousX, unit.getPositionY() - previousY);
        }
    }

    /**
     * Asks the listeners of {@link UnitSteppingEvent} about the calculated step of a unit: a moved step reaches the listener's position, a
     * cancelled step keeps the unit where it is.
     */
    private void askStep(@NotNull MotionState state, @NotNull Unit unit) {
        EventChannel<UnitSteppingEvent> channel = requireAttached(this.stepping);

        if (!channel.isListened()) {
            return;
        }

        StandardMotionStep calculated = this.step;
        UnitSteppingEvent event = channel.prepare();

        event.reset(unit, calculated.getPositionX(), calculated.getPositionY());
        channel.publish(event);

        if (event.isCancelled()) {
            calculated.setPositionX(unit.getPositionX());
            calculated.setPositionY(unit.getPositionY());
            calculated.setFixedPositionX(state.getFixedPositionX(unit));
            calculated.setFixedPositionY(state.getFixedPositionY(unit));
        } else if (event.getPositionX() != calculated.getPositionX() || event.getPositionY() != calculated.getPositionY()) {
            calculated.setPositionX(event.getPositionX());
            calculated.setPositionY(event.getPositionY());
            calculated.setFixedPositionX(event.getPositionX() << FixedPointUtils.FRACTION_BITS);
            calculated.setFixedPositionY(event.getPositionY() << FixedPointUtils.FRACTION_BITS);
        }
    }

    /**
     * Brings the path of a unit that is away from its destination up to date and heads the unit to the path's current waypoint; a unit
     * whose destination cannot be reached stops, unless the path update gave it another destination or unit to follow.
     */
    private void followPath(@NotNull MotionState state, @NotNull Unit unit, @NotNull PathfindingSystem attachedPathfinding) {
        if (this.motionModel.isAtMovementDestination(state, unit)) {
            return;
        }

        EntityRefColumn<Unit> targets = requireAttached(this.targetUnits);
        int destinationX = state.getMovementDestinationX(unit);
        int destinationY = state.getMovementDestinationY(unit);
        Unit targetUnit = targets.get(unit.getIndex());

        if (!attachedPathfinding.updatePath(unit, destinationX, destinationY)) {
            boolean unchanged = state.getMovementDestinationX(unit) == destinationX && state.getMovementDestinationY(unit) == destinationY
                                && targets.get(unit.getIndex()) == targetUnit;

            if (unchanged) {
                this.stop(unit);
            }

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
        UnitType type = unit.findType();
        TypeTable<UnitType> unitTypes = requireAttached(this.content).getTable(UnitType.KIND);

        requireAttached(this.motion).setMotionProfile(unit, type != null ? unitTypes.get(UnitProperties.MOTION_PROFILE, type) : null);
    }
}

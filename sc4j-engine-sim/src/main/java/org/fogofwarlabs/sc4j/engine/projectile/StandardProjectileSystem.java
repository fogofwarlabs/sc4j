package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Flies weapon projectiles in the game's projectile pool by a motion model ({@link MotionModel}) the mod declares: the engine default
 * {@link ProjectileSystem}. A mod registers it under {@link ProjectileSystem#KEY}, lists it as a tick phase and sets the pool capacity of the
 * projectile kind ({@link Projectile#KIND}).
 * {@snippet :
 * builder.setPoolCapacity(Projectile.KIND, 128)
 *        .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(255, motionModel))
 *        .addTickPhase(ProjectileSystem.KEY);
 *}
 * <p>
 * A launched projectile starts at its source with the top speed, acceleration and turn rate of the weapon's projectile motion profile
 * ({@link WeaponProperties#PROJECTILE}), facing its target unit or point. A projectile whose source stands on its target takes the source's
 * heading, or faces up when the movement system gives no engine motion state ({@link MovementSystem#findMotionState()}). A source in the game off
 * the map ({@link Unit#isInWorld()}) launches nothing, and a target unit off the map is no target.
 * <p>
 * Each tick a homing projectile ({@link WeaponProperties#HOMING}) aims at the position of its target while the target is a target: it lives (its
 * pool slot is allocated in the generation of the launch and it has hit points left) and is on the map. A projectile that does not home keeps the
 * target's position at the launch, and a projectile launched at a point flies to that point. Then it makes one motion step
 * ({@link StandardMotionStep}) and turns. A projectile on its destination hits: a homing projectile deals the weapon hit to its target
 * ({@link CombatSystem#dealWeaponDamage}), any other projectile lands at its position ({@link CombatSystem#dealWeaponDamageAt}) and hits its target
 * unit only if the target is still a target and its collision bounds hold the landing point. The source counts only while it lives. A projectile
 * that cannot move hits at once; one that has flown the maximum flight time vanishes without a hit.
 * <p>
 * Events: a launched projectile is announced ({@link ProjectileLaunchedEvent}) before a projectile that cannot move hits; a projectile that hits,
 * vanishes or is removed ({@link #remove}) is announced ({@link ProjectileEndedEvent}) before it leaves the pool. Both carry the credit of the
 * source unit, the owner of the source at the launch and the weapon. Listeners may remove projectiles: a removed projectile neither moves nor
 * hits again, a projectile ends once, and the run of a tick goes on with the next projectile in flight.
 * <p>
 * The system declares the motion columns of the projectiles ({@link MotionState}) and projectile columns for the weapon, the source unit and
 * player, the target unit, the flight time and the homing flag.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached; the projectiles move in pool order. Its
 * state is columns of the projectile pool, part of the state hash and the snapshot.
 */
public class StandardProjectileSystem implements ProjectileSystem, TickPhase {
    /**
     * The ticks a projectile flies at most in {@link StandardRuleset}.
     */
    public static final int DEFAULT_MAXIMUM_FLIGHT_TIME = 120;

    /**
     * The heading step of a projectile that starts on its target from a source without engine heading: up.
     */
    private static final int UP_HEADING_STEP = 0;

    /**
     * The source player column value of a projectile whose source has no owner.
     */
    private static final int NO_PLAYER = -1;

    /**
     * The number of projectiles that end at once, one inside the event of another, before the list of ending projectiles grows.
     */
    private static final int ENDING_CAPACITY = 4;

    private static final @NotNull ColumnKey<IntColumn> WEAPON = ColumnKey.ofInt("projectile.weapon", TypeRegistry.NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> SOURCE_UNIT = EntityRefColumn.key("projectile.source-unit", Unit.KIND,
                                                                                                     ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> SOURCE_PLAYER = ColumnKey.ofInt("projectile.source-player", NO_PLAYER,
                                                                                       ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> TARGET_UNIT = EntityRefColumn.key("projectile.target-unit", Unit.KIND,
                                                                                                     ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> FLIGHT_TIME = ColumnKey.ofInt("projectile.flight-time", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<BooleanColumn> HOMING = ColumnKey.ofBoolean("projectile.homing", false, ColumnReset.ON_ALLOCATE);

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard projectile system is not attached.");
        }

        return value;
    }

    private final int maximumFlightTime;
    private final @NotNull MotionModel motionModel;

    private final @NotNull StandardMotionStep step;
    private final @NotNull DamageCredit credit;
    private final @NotNull List<@NotNull Projectile> ending;

    private @Nullable Game game;

    private @Nullable EntityAllocator<Projectile> projectiles;
    private @Nullable MotionState motion;
    private @Nullable MotionProfileSource properties;

    private @Nullable CombatSystem combat;
    private @Nullable MovementSystem movement;

    private @Nullable EventChannel<ProjectileLaunchedEvent> launched;
    private @Nullable EventChannel<ProjectileEndedEvent> ended;

    private @Nullable Projectile runNext;

    private @Nullable IntColumn weapons;
    private @Nullable EntityRefColumn<Unit> sourceUnits;
    private @Nullable IntColumn sourcePlayers;
    private @Nullable EntityRefColumn<Unit> targetUnits;
    private @Nullable IntColumn flightTimes;
    private @Nullable BooleanColumn homing;

    /**
     * Creates a {@link StandardProjectileSystem} instance; it flies nothing until it is attached.
     *
     * @param maximumFlightTime the number of ticks after which a projectile that has not hit vanishes, at least {@code 1}
     * @param motionModel       the motion model that moves the projectiles
     * @throws IllegalArgumentException if the maximum flight time is below {@code 1}
     */
    public StandardProjectileSystem(int maximumFlightTime, @NotNull MotionModel motionModel) {
        if (maximumFlightTime < 1) {
            throw Exceptions.newIllegalArgumentException("The maximum flight time {0} is below 1.", maximumFlightTime);
        }

        this.maximumFlightTime = maximumFlightTime;
        this.motionModel       = motionModel;

        this.step   = new StandardMotionStep();
        this.credit = new DamageCredit();
        this.ending = new ArrayList<>(ENDING_CAPACITY);

        this.game = null;

        this.projectiles = null;
        this.motion      = null;
        this.properties  = null;

        this.combat   = null;
        this.movement = null;

        this.launched = null;
        this.ended    = null;

        this.runNext = null;

        this.weapons       = null;
        this.sourceUnits   = null;
        this.sourcePlayers = null;
        this.targetUnits   = null;
        this.flightTimes   = null;
        this.homing        = null;
    }

    /**
     * @return the number of projectiles in flight
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getActiveCount() {
        return requireAttached(this.projectiles).getPool().getAllocatedCount();
    }

    /**
     * @return the motion state of the projectiles
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    @ApiStatus.Internal
    public @NotNull MotionState findMotionState() {
        return requireAttached(this.motion);
    }

    /**
     * Finds the weapon that launched a projectile in flight.
     *
     * @param projectile the projectile
     * @return the weapon, or {@code null} if the projectile is not in flight
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable WeaponType findWeapon(@NotNull Projectile projectile) {
        TypeRegistry<WeaponType> weaponTypes = requireAttached(this.game).getContent().getDefinition().getTypes(WeaponType.KIND);
        int index = projectile.getIndex();

        return this.isInFlight(projectile) ? weaponTypes.resolve(requireAttached(this.weapons).get(index)) : null;
    }

    /**
     * Finds the unit that launched a projectile in flight, while it lives.
     *
     * @param projectile the projectile
     * @return the source unit, or {@code null} if the projectile is not in flight or the source no longer lives
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findSourceUnit(@NotNull Projectile projectile) {
        return this.isInFlight(projectile) ? this.findLiving(requireAttached(this.sourceUnits).get(projectile.getIndex())) : null;
    }

    /**
     * Finds the player whose unit launched a projectile in flight: the owner of the source unit at the launch.
     *
     * @param projectile the projectile
     * @return the source player, or {@code null} if the projectile is not in flight or its source had no owner
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Player findSourcePlayer(@NotNull Projectile projectile) {
        int playerIndex = this.isInFlight(projectile) ? requireAttached(this.sourcePlayers).get(projectile.getIndex()) : NO_PLAYER;

        return playerIndex != NO_PLAYER ? requireAttached(this.game).getPlayer(playerIndex) : null;
    }

    /**
     * Finds the target unit of a projectile in flight, while it is a target: it lives and is on the map.
     *
     * @param projectile the projectile
     * @return the target unit, or {@code null} if the projectile is not in flight, flies at a point or its target is gone
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findTargetUnit(@NotNull Projectile projectile) {
        return this.isInFlight(projectile) ? this.findTargetOnMap(requireAttached(this.targetUnits).get(projectile.getIndex())) : null;
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the motion columns of the projectiles and the projectile columns of the weapon, source unit and player, target unit, flight time and
     * homing flag.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        MotionState.declareColumns(registrar, Projectile.KIND);

        for (ColumnKey<?> key : List.of(WEAPON, SOURCE_UNIT, SOURCE_PLAYER, TARGET_UNIT, FLIGHT_TIME, HOMING)) {
            registrar.addColumn(Projectile.KIND, key);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Claims the allocator of the projectile pool and binds its motion state and columns, the motion profile table, the combat and movement
     * systems and the channels of {@link ProjectileLaunchedEvent} and {@link ProjectileEndedEvent}.
     *
     * @param game the game
     * @throws IllegalStateException if the game has no combat system or no movement system
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityAllocator<Projectile> allocator = game.claimAllocator(Projectile.KIND);
        EntityPool<Projectile> pool = allocator.getPool();

        this.game = game;

        this.projectiles = allocator;
        this.motion      = new MotionState(pool, game.getContent().getDefinition().getTypes(MotionProfile.KIND),
                                           this.motionModel.getDirectionResolution());
        this.properties  = new TableMotionProfileSource(game.getContent().getTable(MotionProfile.KIND));

        this.combat   = game.getSystem(CombatSystem.KEY);
        this.movement = game.getSystem(MovementSystem.KEY);

        this.launched = game.getEvents().getChannel(ProjectileLaunchedEvent.TYPE);
        this.ended    = game.getEvents().getChannel(ProjectileEndedEvent.TYPE);

        this.weapons       = pool.getColumn(WEAPON);
        this.sourceUnits   = pool.getColumn(SOURCE_UNIT);
        this.sourcePlayers = pool.getColumn(SOURCE_PLAYER);
        this.targetUnits   = pool.getColumn(TARGET_UNIT);
        this.flightTimes   = pool.getColumn(FLIGHT_TIME);
        this.homing        = pool.getColumn(HOMING);
    }

    /**
     * Launches the projectile of a weapon from a unit at a target unit. The returned projectile has already ended if it hit at once or a listener
     * of its launch removed it.
     * <p>
     * The projectile starts at the source with the values of the weapon's projectile motion profile and heads for the target's position.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetUnit the target unit
     * @return the launched projectile, or {@code null} if the weapon has no projectile, the projectile pool is full or a unit is off the map
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @NotNull Unit targetUnit) {
        if (targetUnit.isInGame() && !targetUnit.isInWorld()) {
            return null;
        }

        return this.launch(weapon, sourceUnit, targetUnit, targetUnit.getPositionX(), targetUnit.getPositionY());
    }

    /**
     * Launches the projectile of a weapon from a unit at a point; it lands there and hits the units its weapon's hit reaches at the point. The
     * returned projectile has already ended if it hit at once or a listener of its launch removed it.
     * <p>
     * The projectile starts at the source with the values of the weapon's projectile motion profile and heads for the point; it does not home.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @return the launched projectile, or {@code null} if the weapon has no projectile, the projectile pool is full or the source is off the map
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, int targetX, int targetY) {
        return this.launch(weapon, sourceUnit, null, targetX, targetY);
    }

    /**
     * Removes a projectile in flight without a hit; it ends ({@link ProjectileEndedEvent}) and leaves the projectile pool. A projectile that is
     * not in flight, or whose end is being announced, is left alone.
     *
     * @param projectile the projectile
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void remove(@NotNull Projectile projectile) {
        this.end(projectile, false);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Homes, moves and turns every projectile in pool order; projectiles on their destination hit and those past the maximum flight time vanish.
     * A projectile that a listener removes before its turn is skipped.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Projectile> pool = requireAttached(this.projectiles).getPool();
        MotionState state = requireAttached(this.motion);
        MotionProfileSource attachedProperties = requireAttached(this.properties);
        IntColumn attachedFlightTimes = requireAttached(this.flightTimes);
        Projectile projectile = pool.findFirstUsed();

        while (projectile != null) {
            this.runNext = pool.findNextUsed(projectile);

            int index = projectile.getIndex();
            Unit target = this.findTargetOnMap(requireAttached(this.targetUnits).get(index));

            if (target != null && requireAttached(this.homing).get(index)) {
                this.aim(state, projectile, target.getPositionX(), target.getPositionY());
            }

            this.motionModel.update(this.step, state, projectile, attachedProperties);
            this.step.commit(state, projectile);
            this.motionModel.updateFacing(state, projectile, attachedProperties);

            attachedFlightTimes.set(index, attachedFlightTimes.get(index) + 1);

            if (this.motionModel.isAtMovementDestination(state, projectile)) {
                this.hit(projectile);
            } else if (attachedFlightTimes.get(index) >= this.maximumFlightTime) {
                this.end(projectile, false);
            }

            projectile = this.runNext;
        }
    }

    private @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @Nullable Unit targetUnit, int targetX, int targetY) {
        Game attachedGame = requireAttached(this.game);
        TypeTable<WeaponType> weaponTypes = attachedGame.getContent().getTable(WeaponType.KIND);
        MotionProfile motionProfile = weaponTypes.get(WeaponProperties.PROJECTILE, weapon);

        if (motionProfile == null || sourceUnit.isInGame() && !sourceUnit.isInWorld()) {
            return null;
        }

        Projectile projectile = requireAttached(this.projectiles).allocate();

        if (projectile == null) {
            return null;
        }

        MotionState state = requireAttached(this.motion);
        TypeTable<MotionProfile> motionProfiles = attachedGame.getContent().getTable(MotionProfile.KIND);
        Player sourceOwner = sourceUnit.findOwner();
        int x = sourceUnit.getPositionX();
        int y = sourceUnit.getPositionY();
        Direction heading = x == targetX && y == targetY
                            ? this.getSourceHeading(sourceUnit)
                            : state.getDirectionResolution().get(this.motionModel.calculateDirection(targetX - x, targetY - y));
        int index = projectile.getIndex();

        state.setMotionProfile(projectile, motionProfile);
        projectile.setPosition(x, y);
        state.setFixedPositionX(projectile, x << FixedPointUtils.FRACTION_BITS);
        state.setFixedPositionY(projectile, y << FixedPointUtils.FRACTION_BITS);
        state.setTopSpeed(projectile, motionProfiles.get(MotionProperties.TOP_SPEED, motionProfile));
        state.setAcceleration(projectile, motionProfiles.get(MotionProperties.ACCELERATION, motionProfile));
        state.setTurnRate(projectile, motionProfiles.get(MotionProperties.TURN_RATE, motionProfile));
        state.setHeading(projectile, heading);
        state.setTargetHeading(projectile, heading);
        this.motionModel.setDirection(state, projectile, heading.getStep());
        this.aim(state, projectile, targetX, targetY);

        requireAttached(this.weapons).set(index, weaponTypes.indexOf(weapon));
        requireAttached(this.sourceUnits).set(index, sourceUnit);
        requireAttached(this.sourcePlayers).set(index, sourceOwner != null ? sourceOwner.getIndex() : NO_PLAYER);
        requireAttached(this.targetUnits).set(index, targetUnit);
        requireAttached(this.flightTimes).set(index, 0);
        requireAttached(this.homing).set(index, targetUnit != null && weaponTypes.get(WeaponProperties.HOMING, weapon));

        int generation = requireAttached(this.projectiles).getPool().getGeneration(index);
        EventChannel<ProjectileLaunchedEvent> channel = requireAttached(this.launched);

        if (channel.isListened()) {
            ProjectileLaunchedEvent event = channel.prepare();

            event.set(projectile, this.fillCredit(projectile), targetUnit, targetX, targetY);
            channel.publish(event);
        }

        if (this.isInFlight(projectile, generation) && state.getTopSpeed(projectile) == 0) {
            this.hit(projectile);
        }

        return projectile;
    }

    /**
     * Returns the heading of a projectile that starts on its target: the source's heading in the motion state of the movement system, or up if
     * the movement system keeps its own motion model.
     */
    private @NotNull Direction getSourceHeading(@NotNull Unit sourceUnit) {
        DirectionResolution resolution = requireAttached(this.motion).getDirectionResolution();
        MotionState sourceMotion = requireAttached(this.movement).findMotionState();

        if (sourceMotion == null) {
            return resolution.get(UP_HEADING_STEP);
        }

        return sourceMotion.getHeading(sourceUnit).toResolution(resolution);
    }

    private void aim(@NotNull MotionState state, @NotNull Projectile projectile, int x, int y) {
        if (state.getMovementDestinationX(projectile) == x && state.getMovementDestinationY(projectile) == y) {
            return;
        }

        state.setMovementDestinationX(projectile, x);
        state.setMovementDestinationY(projectile, y);
        state.setMovementWaypointX(projectile, x);
        state.setMovementWaypointY(projectile, y);
        state.setDirectionTargetX(projectile, x);
        state.setDirectionTargetY(projectile, y);
        state.setMovementFlags(projectile, state.getMovementFlags(projectile).with(MovementFlag.ORDERED).without(MovementFlag.BRAKING));
    }

    /**
     * Deals the hit of a projectile in flight and ends it, unless a listener of the hit removed it.
     */
    private void hit(@NotNull Projectile projectile) {
        int index = projectile.getIndex();
        int generation = requireAttached(this.projectiles).getPool().getGeneration(index);
        Game attachedGame = requireAttached(this.game);
        WeaponType weapon = attachedGame.getContent().getDefinition().getTypes(WeaponType.KIND).resolve(requireAttached(this.weapons).get(index));
        Unit source = this.findLiving(requireAttached(this.sourceUnits).get(index));
        Unit target = this.findTargetOnMap(requireAttached(this.targetUnits).get(index));
        CombatSystem attachedCombat = requireAttached(this.combat);

        if (weapon != null && requireAttached(this.homing).get(index)) {
            if (target != null) {
                attachedCombat.dealWeaponDamage(weapon, source, target);
            }
        } else if (weapon != null) {
            int x = projectile.getPositionX();
            int y = projectile.getPositionY();
            Unit landedOn = target != null && this.isInCollisionBounds(target, x, y) ? target : null;

            attachedCombat.dealWeaponDamageAt(weapon, source, landedOn, x, y);
        }

        if (this.isInFlight(projectile, generation)) {
            this.end(projectile, true);
        }
    }

    /**
     * Announces the end of a projectile in flight ({@link ProjectileEndedEvent}) and frees its pool slot. A projectile that is not in flight or
     * whose end is being announced is left alone; the run of the tick moves past a projectile it frees.
     */
    private void end(@NotNull Projectile projectile, boolean hit) {
        if (!this.isInFlight(projectile) || this.ending.contains(projectile)) {
            return;
        }

        EventChannel<ProjectileEndedEvent> channel = requireAttached(this.ended);

        if (channel.isListened()) {
            ProjectileEndedEvent event = channel.prepare();

            event.set(projectile, this.fillCredit(projectile), this.findTargetUnit(projectile), projectile.getPositionX(), projectile.getPositionY(),
                      hit);
            this.ending.add(projectile);

            try {
                channel.publish(event);
            } finally {
                this.ending.remove(projectile);
            }
        }

        EntityAllocator<Projectile> allocator = requireAttached(this.projectiles);

        if (projectile == this.runNext) {
            this.runNext = allocator.getPool().findNextUsed(projectile);
        }

        allocator.free(projectile);
    }

    /**
     * Fills the credit of a projectile in flight: its living source unit, the owner of the source at the launch and the weapon.
     */
    private @NotNull DamageCredit fillCredit(@NotNull Projectile projectile) {
        this.credit.set(this.findSourceUnit(projectile), this.findSourcePlayer(projectile), this.findWeapon(projectile));

        return this.credit;
    }

    private boolean isInFlight(@NotNull Projectile projectile) {
        return requireAttached(this.projectiles).getPool().isAllocated(projectile.getIndex());
    }

    /**
     * Checks whether a projectile is still in the flight it had in a generation of its pool slot: no listener removed it in between.
     */
    private boolean isInFlight(@NotNull Projectile projectile, int generation) {
        return this.isInFlight(projectile) && requireAttached(this.projectiles).getPool().getGeneration(projectile.getIndex()) == generation;
    }

    private boolean isInCollisionBounds(@NotNull Unit unit, int x, int y) {
        UnitType type = unit.findType();

        if (type == null) {
            return unit.getPositionX() == x && unit.getPositionY() == y;
        }

        TypeTable<UnitType> unitTypes = requireAttached(this.game).getContent().getTable(UnitType.KIND);
        IntColumn shapes = unitTypes.getColumn(UnitProperties.COLLISION);
        int offset = unitTypes.indexOf(type) * CollisionShapeProperty.VALUE_COUNT;
        int left = unit.getPositionX() - shapes.get(offset + CollisionShapeProperty.LEFT_OFFSET);
        int right = unit.getPositionX() + shapes.get(offset + CollisionShapeProperty.RIGHT_OFFSET);
        int top = unit.getPositionY() - shapes.get(offset + CollisionShapeProperty.UP_OFFSET);
        int bottom = unit.getPositionY() + shapes.get(offset + CollisionShapeProperty.DOWN_OFFSET);

        return x >= left && x <= right && y >= top && y <= bottom;
    }

    /**
     * Returns the unit if it still lives: its pool slot is allocated in the same generation and it has hit points left.
     */
    private @Nullable Unit findLiving(@Nullable Unit unit) {
        return unit != null && requireAttached(this.combat).getHitPoints(unit) > 0 ? unit : null;
    }

    /**
     * Returns the unit if it is still a target: it lives and is not in the game off the map.
     */
    private @Nullable Unit findTargetOnMap(@Nullable Unit unit) {
        Unit living = this.findLiving(unit);

        return living != null && (!living.isInGame() || living.isInWorld()) ? living : null;
    }
}

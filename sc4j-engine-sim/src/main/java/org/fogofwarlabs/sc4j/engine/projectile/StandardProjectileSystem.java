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
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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
 * ({@link WeaponProperties#PROJECTILE}), facing its target; a projectile whose source stands on its target takes the source's heading, or faces up
 * when the movement system keeps its own motion model and gives no engine heading ({@link MovementSystem#getMotionState()}). Each tick a homing
 * projectile ({@link WeaponProperties#HOMING}) homes on its target while the target lives (its unit slot still allocated in the generation of the
 * launch, with hit points above {@code 0} in a game with a combat system): its destination, waypoint and direction target become the target's
 * position; a projectile that does not home keeps the target's position at the launch. Then it makes one motion step ({@link StandardMotionStep}) and
 * turns. A projectile standing on its destination hits: a homing projectile's living target takes the weapon hit from the source
 * ({@link CombatSystem#dealWeaponDamage}; the source only while it lives); a projectile that does not home lands at its position
 * ({@link CombatSystem#dealWeaponDamageAt}) and hits its target only if the target still lives and its collision bounds hold the landing point. Then
 * the projectile's slot is freed. A projectile whose motion profile cannot move hits at once; one that has flown the maximum flight time vanishes
 * without a hit.
 * <p>
 * The system declares the motion columns of the projectiles ({@link MotionState}) and the projectile columns of the weapon, the source and the
 * target unit (references that read as {@code null} once the unit is freed), the flight time and the homing flag.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached; the projectiles move in slot order. Its
 * state is columns of the projectile pool, part of the pool's hash and snapshot.
 */
public final class StandardProjectileSystem implements ProjectileSystem, TickPhase {
    /**
     * The ticks a projectile flies at most in the standard ruleset.
     */
    public static final int DEFAULT_MAXIMUM_FLIGHT_TIME = 120;

    /**
     * The heading step of a projectile that starts on its target from a source without engine heading: up, the step a new motion state starts
     * with.
     */
    private static final int UP_HEADING_STEP = 0;

    private static final @NotNull ColumnKey<IntColumn> WEAPON = ColumnKey.ofInt("projectile.weapon", TypeRegistry.NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> SOURCE_UNIT = EntityRefColumn.key("projectile.source-unit", Unit.KIND,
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

    private @Nullable Game game;

    private @Nullable EntityAllocator<Projectile> projectiles;
    private @Nullable MotionState motion;
    private @Nullable MotionProfileSource properties;

    private @Nullable CombatSystem combat;
    private @Nullable MovementSystem movement;

    private @Nullable HookList<ProjectileEndHook> endedHooks;

    private @Nullable IntColumn weapons;
    private @Nullable EntityRefColumn<Unit> sourceUnits;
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

        this.step = new StandardMotionStep();

        this.game = null;

        this.projectiles = null;
        this.motion      = null;
        this.properties  = null;

        this.combat   = null;
        this.movement = null;

        this.endedHooks = null;

        this.weapons     = null;
        this.sourceUnits = null;
        this.targetUnits = null;
        this.flightTimes = null;
        this.homing      = null;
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
     * @return the motion state of the projectiles, with the direction resolution of this system
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull MotionState getMotionState() {
        return requireAttached(this.motion);
    }

    /**
     * Returns the weapon that launched a projectile in flight.
     *
     * @param projectile the projectile
     * @return the weapon, or {@code null} if the projectile is not in flight
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable WeaponType getWeapon(@NotNull Projectile projectile) {
        TypeRegistry<WeaponType> weaponTypes = requireAttached(this.game).getContent().getDefinition().getTypes(WeaponType.KIND);
        int index = projectile.getIndex();

        return requireAttached(this.projectiles).getPool().isAllocated(index) ? weaponTypes.resolve(requireAttached(this.weapons).get(index)) : null;
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the motion columns of the projectiles and the projectile columns of the weapon, source, target, flight time and homing flag.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        MotionState.declareColumns(registrar, Projectile.KIND);

        for (ColumnKey<?> key : List.of(WEAPON, SOURCE_UNIT, TARGET_UNIT, FLIGHT_TIME, HOMING)) {
            registrar.addColumn(Projectile.KIND, key);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Claims the allocator of the projectile pool and binds the pool with its motion state and columns, the motion profile table, the combat and
     * movement systems and the {@link ProjectileSystem#PROJECTILE_ENDED} hooks.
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

        this.endedHooks = game.getHooks(PROJECTILE_ENDED);

        this.weapons     = pool.getColumn(WEAPON);
        this.sourceUnits = pool.getColumn(SOURCE_UNIT);
        this.targetUnits = pool.getColumn(TARGET_UNIT);
        this.flightTimes = pool.getColumn(FLIGHT_TIME);
        this.homing      = pool.getColumn(HOMING);
    }

    /**
     * Launches the projectile of a weapon from a unit at a target unit.
     * <p>
     * The projectile starts at the source facing the target (the source's heading when it stands on the target, or up for a source without
     * engine heading), with the values of the weapon's projectile motion profile, heading for the target's position.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetUnit the target unit
     * @return {@code true} if a projectile was launched, {@code false} if the weapon has no projectile or the projectile pool is full
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @NotNull Unit targetUnit) {
        Game attachedGame = requireAttached(this.game);
        TypeTable<WeaponType> weaponTypes = attachedGame.getContent().getTable(WeaponType.KIND);
        MotionProfile motionProfile = weaponTypes.get(WeaponProperties.PROJECTILE, weapon);

        if (motionProfile == null) {
            return false;
        }

        Projectile projectile = requireAttached(this.projectiles).allocate();

        if (projectile == null) {
            return false;
        }

        MotionState state = requireAttached(this.motion);
        TypeTable<MotionProfile> motionProfiles = attachedGame.getContent().getTable(MotionProfile.KIND);
        int x = sourceUnit.getPositionX();
        int y = sourceUnit.getPositionY();
        Direction heading = x == targetUnit.getPositionX() && y == targetUnit.getPositionY()
                            ? this.getSourceHeading(sourceUnit)
                            : state.getDirectionResolution().get(this.motionModel.calculateDirection(targetUnit.getPositionX() - x,
                                                                                                     targetUnit.getPositionY() - y));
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
        this.aim(state, projectile, targetUnit);

        requireAttached(this.weapons).set(index, weaponTypes.indexOf(weapon));
        requireAttached(this.sourceUnits).set(index, sourceUnit);
        requireAttached(this.targetUnits).set(index, targetUnit);
        requireAttached(this.flightTimes).set(index, 0);
        requireAttached(this.homing).set(index, weaponTypes.get(WeaponProperties.HOMING, weapon));

        if (state.getTopSpeed(projectile) == 0) {
            this.hit(projectile);
        }

        return true;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Homes, moves and turns every projectile in slot order, lets the projectiles on their destination hit and those that flew the maximum flight
     * time vanish.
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
        Projectile projectile = pool.getFirstUsed();

        while (projectile != null) {
            Projectile next = pool.getNextUsed(projectile);
            int index = projectile.getIndex();
            Unit target = this.findLiving(requireAttached(this.targetUnits).get(index));

            if (target != null && requireAttached(this.homing).get(index)) {
                this.aim(state, projectile, target);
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

            projectile = next;
        }
    }

    /**
     * Returns the heading of a projectile that starts on its target: the source's heading in the motion state of the movement system, or up if
     * the movement system keeps its own motion model.
     */
    private @NotNull Direction getSourceHeading(@NotNull Unit sourceUnit) {
        DirectionResolution resolution = requireAttached(this.motion).getDirectionResolution();
        MotionState sourceMotion = requireAttached(this.movement).getMotionState();

        if (sourceMotion == null) {
            return resolution.get(UP_HEADING_STEP);
        }

        return sourceMotion.getHeading(sourceUnit).toResolution(resolution);
    }

    private void aim(@NotNull MotionState state, @NotNull Projectile projectile, @NotNull Unit target) {
        int x = target.getPositionX();
        int y = target.getPositionY();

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

    private void hit(@NotNull Projectile projectile) {
        int index = projectile.getIndex();
        Game attachedGame = requireAttached(this.game);
        WeaponType weapon = attachedGame.getContent().getDefinition().getTypes(WeaponType.KIND).resolve(requireAttached(this.weapons).get(index));
        Unit source = this.findLiving(requireAttached(this.sourceUnits).get(index));
        Unit target = this.findLiving(requireAttached(this.targetUnits).get(index));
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

        this.end(projectile, true);
    }

    /**
     * Announces the end of a projectile to the {@link ProjectileSystem#PROJECTILE_ENDED} hooks in registration order and frees its slot.
     */
    private void end(@NotNull Projectile projectile, boolean hit) {
        HookList<ProjectileEndHook> hooks = requireAttached(this.endedHooks);
        WeaponType weapon = this.getWeapon(projectile);

        for (int index = 0; index < hooks.size(); index++) {
            hooks.get(index).onProjectileEnded(projectile, weapon, hit);
        }

        requireAttached(this.projectiles).free(projectile);
    }

    private boolean isInCollisionBounds(@NotNull Unit unit, int x, int y) {
        UnitType type = unit.getType();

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
     * Returns a unit the projectile remembers if it still lives: its slot is allocated in the same generation and it has hit points left.
     */
    private @Nullable Unit findLiving(@Nullable Unit unit) {
        return unit != null && requireAttached(this.combat).getHitPoints(unit) > 0 ? unit : null;
    }
}

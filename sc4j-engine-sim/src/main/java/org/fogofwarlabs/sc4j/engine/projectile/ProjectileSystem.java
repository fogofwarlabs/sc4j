package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Flies the projectiles of weapons: the combat system launches one when a weapon with a projectile fires, and the projectile hits its target
 * when it arrives ({@link CombatSystem#dealWeaponDamage}). A mod without projectiles registers none and gets
 * {@link InstantHitProjectiles}: its weapons then hit at once.
 * <p>
 * Determinism contract: a launch takes the first free pool slot of the game's projectile pool and draws no random value; the projectiles move
 * in pool order once per running tick of the system's phase, and a projectile hits in its own step, in that order.
 * <p>
 * The engine default ({@link StandardProjectileSystem}) is also a {@link TickPhase} that the mod lists by the system's key; an implementation
 * without a tick phase moves its projectiles where its own sequence calls it.
 * <p>
 * An implementation with a motion model of its own gives no engine motion state ({@link #findMotionState()} is {@code null}); the engine parts
 * that read the motion state then give its projectiles no visual and move none of them.
 * <p>
 * A source unit in the game off the map ({@link Unit#isInWorld()}) launches nothing, and a target unit off the map is no target.
 * <p>
 * Events: an implementation announces, at the points where its rules have them, a launched projectile ({@link ProjectileLaunchedEvent}) at its
 * start position, and a projectile that ends ({@link ProjectileEndedEvent}) when it arrived and its hit is dealt, when it vanishes without hitting
 * or when it is removed; with its last position, before it leaves the projectile pool. {@link StandardProjectileSystem} announces both.
 */
public interface ProjectileSystem extends GameSystem {
    /**
     * The key of the projectile system.
     */
    @NotNull SystemKey<ProjectileSystem> KEY = SystemKey.of("projectiles", ProjectileSystem.class, InstantHitProjectiles::new);

    /**
     * @return the number of projectiles in flight
     */
    int getActiveCount();

    /**
     * Returns the engine motion state of the projectiles, for the engine's own systems and views.
     * <p>
     * The default returns {@code null}.
     *
     * @return the motion state of the projectiles, or {@code null} for a system with its own motion model or without projectiles
     */
    @ApiStatus.Internal
    default @Nullable MotionState findMotionState() {
        return null;
    }

    /**
     * Finds the weapon that launched a projectile in flight.
     *
     * @param projectile the projectile
     * @return the weapon, or {@code null} if the projectile is not in flight
     */
    @Nullable WeaponType findWeapon(@NotNull Projectile projectile);

    /**
     * Finds the unit that launched a projectile in flight, while it lives.
     *
     * @param projectile the projectile
     * @return the source unit, or {@code null} if the projectile is not in flight or the source no longer lives
     */
    @Nullable Unit findSourceUnit(@NotNull Projectile projectile);

    /**
     * Finds the player whose unit launched a projectile in flight: the owner of the source unit at the launch.
     *
     * @param projectile the projectile
     * @return the source player, or {@code null} if the projectile is not in flight or its source had no owner
     */
    @Nullable Player findSourcePlayer(@NotNull Projectile projectile);

    /**
     * Finds the target unit of a projectile in flight, while it is a target: it lives and is in the world.
     *
     * @param projectile the projectile
     * @return the target unit, or {@code null} if the projectile is not in flight, flies at a point or its target is gone
     */
    @Nullable Unit findTargetUnit(@NotNull Projectile projectile);


    /**
     * Launches the projectile of a weapon from a unit at a target unit. The returned projectile has already ended if it hit at once or a listener
     * of its launch removed it.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetUnit the target unit
     * @return the launched projectile, or {@code null} if the weapon has no projectile, the projectile pool is full or a unit is off the map
     */
    @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @NotNull Unit targetUnit);

    /**
     * Launches the projectile of a weapon from a unit at a point; it lands there and hits the units its weapon's hit reaches at the point. The
     * returned projectile has already ended if it hit at once or a listener of its launch removed it.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @return the launched projectile, or {@code null} if the weapon has no projectile, the projectile pool is full or the source is off the map
     * @throws UnsupportedOperationException if the implementation launches projectiles only at units
     */
    @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, int targetX, int targetY);

    /**
     * Removes a projectile in flight without a hit; it ends ({@link ProjectileEndedEvent}) and leaves the projectile pool. A projectile that is
     * not in flight is left alone.
     *
     * @param projectile the projectile
     * @throws UnsupportedOperationException if the implementation cannot remove projectiles
     */
    void remove(@NotNull Projectile projectile);
}

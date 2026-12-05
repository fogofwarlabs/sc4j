package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Flies the projectiles of weapons: the combat system launches one when a weapon with a projectile fires, and the projectile hits its target
 * when it arrives ({@link org.fogofwarlabs.sc4j.engine.combat.CombatSystem#dealWeaponDamage}). The system is a tick phase the mod lists where
 * projectiles fly. A mod without projectiles registers none and gets {@link InstantHitProjectiles}: its weapons then hit at once.
 * <p>
 * Determinism contract: a launch takes the first free slot of the game's projectile pool and draws no random value; the projectiles move in
 * slot order once per running tick of the system's phase, and a projectile hits in its own step, in that order.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 * <p>
 * A game whose projectiles move by a motion model of its own implements the interface over it and gives no engine motion state
 * ({@link #getMotionState()} is {@code null}). The engine parts that read the motion state then leave its projectiles to the game: the
 * projectile visual binding gives them no visual, the standard movement effects move none of them, and a client view that reads the motion
 * state shows none.
 */
public interface ProjectileSystem extends GameSystem {
    /**
     * The key of the projectile system.
     */
    @NotNull SystemKey<ProjectileSystem> KEY = SystemKey.of("projectiles", ProjectileSystem.class);
    /**
     * The point a projectile ends at: when it arrived and its hit is dealt, or when it vanishes without hitting; at its last position, before it
     * leaves the projectile pool ({@link HookComposition#EVERY_IN_ORDER}).
     */
    @NotNull HookPoint<ProjectileEndHook> PROJECTILE_ENDED = HookPoint.of("projectile.ended", ProjectileEndHook.class, HookComposition.EVERY_IN_ORDER);

    /**
     * @return the number of projectiles in flight
     */
    int getActiveCount();

    /**
     * @return the motion state of the projectiles, with the direction resolution of this system, or {@code null} for a system that gives no engine motion state: one that keeps its own motion model, or one that flies no projectiles
     */
    @Nullable MotionState getMotionState();

    /**
     * Returns the weapon that launched a projectile in flight.
     *
     * @param projectile the projectile
     * @return the weapon, or {@code null} if the projectile is not in flight
     */
    @Nullable WeaponType getWeapon(@NotNull Projectile projectile);


    /**
     * Launches the projectile of a weapon from a unit at a target unit.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetUnit the target unit
     * @return {@code true} if a projectile was launched, {@code false} if the weapon has no projectile or the projectile pool is full
     */
    boolean launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @NotNull Unit targetUnit);
}

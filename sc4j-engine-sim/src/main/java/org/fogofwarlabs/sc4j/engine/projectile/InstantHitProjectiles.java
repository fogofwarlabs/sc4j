package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Flies no projectiles: the {@link ProjectileSystem} of a game whose weapons hit at once, which the game definition registers when the mod registers
 * none. A launch launches nothing, so the combat system deals the hit itself
 * ({@link org.fogofwarlabs.sc4j.engine.combat.CombatSystem#dealWeaponDamage}) and no projectile ends ({@link ProjectileSystem#PROJECTILE_ENDED}).
 * It keeps no state, and its phase does nothing.
 */
public final class InstantHitProjectiles implements ProjectileSystem, TickPhase {
    /**
     * Creates an {@link InstantHitProjectiles} instance.
     */
    public InstantHitProjectiles() {
    }

    /**
     * @return {@code 0}: no projectile is ever in flight
     */
    @Override
    public int getActiveCount() {
        return 0;
    }

    /**
     * @return {@code null}: the system flies no projectiles
     */
    @Override
    public @Nullable MotionState getMotionState() {
        return null;
    }

    /**
     * Returns the weapon that launched a projectile in flight.
     *
     * @param projectile the projectile
     * @return {@code null}: no projectile is ever in flight
     */
    @Override
    public @Nullable WeaponType getWeapon(@NotNull Projectile projectile) {
        return null;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The instant hits use nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Launches the projectile of a weapon from a unit at a target unit.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetUnit the target unit
     * @return {@code false}: no projectile is launched, the caller deals the hit at once
     */
    @Override
    public boolean launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @NotNull Unit targetUnit) {
        return false;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * No projectile flies.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}

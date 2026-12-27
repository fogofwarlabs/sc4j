package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Flies no projectiles: the {@link ProjectileSystem} the game definition registers when the mod registers none. A launch launches nothing, so
 * the combat system deals the hit at once ({@link org.fogofwarlabs.sc4j.engine.combat.CombatSystem#dealWeaponDamage}). It keeps no state, and
 * its phase does nothing.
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
     * Finds the weapon that launched a projectile in flight.
     *
     * @param projectile the projectile
     * @return {@code null}: no projectile is ever in flight
     */
    @Override
    public @Nullable WeaponType findWeapon(@NotNull Projectile projectile) {
        return null;
    }

    /**
     * Finds the unit that launched a projectile in flight, while it lives.
     *
     * @param projectile the projectile
     * @return {@code null}: no projectile is ever in flight
     */
    @Override
    public @Nullable Unit findSourceUnit(@NotNull Projectile projectile) {
        return null;
    }

    /**
     * Finds the player whose unit launched a projectile in flight: the owner of the source unit at the launch.
     *
     * @param projectile the projectile
     * @return {@code null}: no projectile is ever in flight
     */
    @Override
    public @Nullable Player findSourcePlayer(@NotNull Projectile projectile) {
        return null;
    }

    /**
     * Finds the target unit of a projectile in flight, while it is a target: it lives and is on the map.
     *
     * @param projectile the projectile
     * @return {@code null}: no projectile is ever in flight
     */
    @Override
    public @Nullable Unit findTargetUnit(@NotNull Projectile projectile) {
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
     * @return {@code null}: no projectile is launched, the caller deals the hit at once
     */
    @Override
    public @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @NotNull Unit targetUnit) {
        return null;
    }

    /**
     * Launches the projectile of a weapon from a unit at a point.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @return {@code null}: no projectile is launched, the caller deals the hit at once
     */
    @Override
    public @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, int targetX, int targetY) {
        return null;
    }

    /**
     * Removes a projectile in flight without a hit.
     * <p>
     * No projectile is ever in flight, so nothing is removed.
     *
     * @param projectile the projectile
     */
    @Override
    public void remove(@NotNull Projectile projectile) {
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

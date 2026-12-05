package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Hears that a projectile ends ({@link ProjectileSystem#PROJECTILE_ENDED}), for example to start the visual of its impact.
 */
@FunctionalInterface
public interface ProjectileEndHook {
    /**
     * Called when a projectile ends, at its last position, after its hit is dealt and before it leaves the projectile pool.
     *
     * @param projectile the projectile
     * @param weapon     the weapon that launched it, or {@code null} if the content has none of the stored index
     * @param hit        {@code true} if the projectile arrived and hit, {@code false} if it vanished without hitting
     */
    void onProjectileEnded(@NotNull Projectile projectile, @Nullable WeaponType weapon, boolean hit);
}

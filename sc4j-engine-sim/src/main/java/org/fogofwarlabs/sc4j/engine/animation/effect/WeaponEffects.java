package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.jetbrains.annotations.NotNull;

/**
 * Fires the weapons an animation asks to fire ({@code FireWeapon}): a direct hit or a projectile launch. The engine default is
 * {@link StandardWeaponEffects}.
 */
public interface WeaponEffects extends AnimationService {
    /**
     * Fires a weapon of the unit an animated entity shows.
     *
     * @param animated   the animated entity
     * @param mountIndex the index of the weapon mount among the unit's mounts ({@code UnitProperties.WEAPONS})
     */
    void fireWeapon(@NotNull Animated animated, int mountIndex);
}

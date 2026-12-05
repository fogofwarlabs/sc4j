package org.fogofwarlabs.sc4j.engine.animation.instruction;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationContext;
import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationStep;
import org.fogofwarlabs.sc4j.engine.animation.effect.WeaponEffects;
import org.jetbrains.annotations.NotNull;

/**
 * Fires the weapon of one mount of the animated unit ({@link WeaponEffects#fireWeapon}) and goes on. The mount is an index among the unit's
 * weapon mounts ({@code UnitProperties.WEAPONS}), so one program serves every unit type whose mounts list the weapon at that index.
 */
public final class FireWeapon extends AnimationInstruction {
    private final int mountIndex;

    /**
     * Creates a {@link FireWeapon} instance.
     *
     * @param mountIndex the index of the weapon mount among the unit's mounts, at least {@code 0}
     * @throws IllegalArgumentException if the mount index is negative
     */
    public FireWeapon(int mountIndex) {
        if (mountIndex < 0) {
            throw Exceptions.newIllegalArgumentException("The weapon mount index must not be negative: {0}", mountIndex);
        }

        this.mountIndex = mountIndex;
    }

    /**
     * @return the index of the weapon mount among the unit's mounts, {@code 0} for its first mount
     */
    public int getMountIndex() {
        return this.mountIndex;
    }


    /**
     * Runs this instruction for the animated object of the context.
     * <p>
     * Fires the weapon through the game's {@link WeaponEffects} and continues at the next position; a game without them fails with an
     * {@link IllegalStateException}.
     *
     * @param context the running animation of one object
     * @return how the program continues
     */
    @Override
    public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
        context.require(WeaponEffects.class).fireWeapon(context.getAnimated(), this.mountIndex);

        return AnimationStep.CONTINUE;
    }
}

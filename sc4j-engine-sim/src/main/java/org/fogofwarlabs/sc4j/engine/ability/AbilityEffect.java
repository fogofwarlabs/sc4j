package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.jetbrains.annotations.NotNull;

/**
 * Says what an ability does when a unit uses it. A game gives the {@link StandardAbilitySystem} one effect per ability order type
 * ({@link StandardAbilitySystem.Builder#setEffect}); one effect may serve several abilities and reads its own numbers from properties of the
 * ability that the game declares.
 * <p>
 * Determinism contract: an effect reads and changes only the simulation state, through the game's systems, and allocates nothing per call.
 */
public interface AbilityEffect {
    /**
     * Checks whether the effect may take place for a use, beyond the checks of the ability system (owner, completion, energy, cooldown, target
     * filter). Previews ask it too, so it changes nothing.
     * <p>
     * The default allows every use.
     *
     * @param cast the use: the caster, the ability and the target
     * @return {@link ActionVerdict#ALLOWED} if the effect may take place, else why not
     */
    default @NotNull ActionVerdict check(@NotNull AbilityCast cast) {
        return ActionVerdict.ALLOWED;
    }

    /**
     * Lets the effect take place for a use the ability system allowed, after the energy is paid and the cooldown started.
     *
     * @param cast the use: the caster, the ability and the target
     */
    void apply(@NotNull AbilityCast cast);
}

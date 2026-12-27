package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.jetbrains.annotations.NotNull;

/**
 * Lets units use their abilities. An ability is an order type that a unit type lists ({@link UnitProperties#ABILITIES}); its values are
 * properties of the order type: the energy it costs ({@link OrderProperties#ENERGY_COST}), its cooldown ({@link OrderProperties#COOLDOWN}),
 * its range ({@link OrderProperties#CAST_RANGE}) and the units it selects ({@link OrderProperties#TARGETS}). A unit gets an ability order like
 * any order; the requirement of the order is {@link RequirementAction#ISSUE_ORDER}, and its behavior ({@link CastBehavior}) uses the ability
 * through {@link #cast}. A use without order is the same {@link #cast}.
 * <p>
 * The system holds the cooldown of each ability of each unit ({@link #getCooldown}, {@link #setCooldown}). A use takes the energy the ability
 * costs from the {@link EnergySystem}; in a game without energy system a unit has no energy, so only an ability without cost is used there.
 * <p>
 * The system is optional: a game without abilities registers none, and other systems look for it with {@link Game#findSystem}.
 * <p>
 * Refusals: {@link #check} and {@link #cast} answer {@link ActionVerdict#NOT_ENOUGH_ENERGY} for a unit with less energy than the ability costs
 * and {@link ActionVerdict#COOLING_DOWN} for an ability whose cooldown runs, besides the refusals of the owner, completion and target.
 * <p>
 * Events: every use publishes {@link AbilityCastEvent} after the ability took effect. There is no event before a use.
 * <p>
 * Determinism contract: the queries and checks read the simulation state only, draw no random value and allocate nothing; a use changes the
 * caster's energy and cooldown, then what the ability does.
 */
public interface AbilitySystem extends GameSystem {
    /**
     * The key of the ability system.
     */
    @NotNull SystemKey<AbilitySystem> KEY = SystemKey.of("abilities", AbilitySystem.class);

    /**
     * Checks whether a unit may use an ability on a target now, wherever the target is.
     *
     * @param caster  the unit that would use the ability
     * @param ability the ability order type
     * @param target  what the ability is aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     * @return {@link ActionVerdict#ALLOWED} if the unit may use the ability, else why not
     */
    @NotNull ActionVerdict check(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTarget target);

    /**
     * Lets a unit use an ability on a target if it may ({@link #check}), wherever the target is: takes the energy, starts the cooldown, lets the
     * ability take effect and publishes {@link AbilityCastEvent}.
     *
     * @param caster  the unit that uses the ability
     * @param ability the ability order type
     * @param target  what the ability is aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     * @return the verdict of the check; the ability was used if it is allowed
     */
    @NotNull ActionVerdict cast(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTarget target);

    /**
     * Checks whether a target is within the range of an ability of a unit, so the unit uses it where it stands.
     *
     * @param caster  the unit that uses the ability
     * @param ability the ability order type
     * @param target  what the ability is aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     * @return {@code true} if the target is within the range, {@code false} otherwise
     */
    boolean isInRange(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTarget target);

    /**
     * Returns the ticks until a unit may use an ability again.
     *
     * @param unit    the unit
     * @param ability the ability order type
     * @return the ticks, {@code 0} for an ability that is ready or that the unit's type does not list
     */
    int getCooldown(@NotNull Unit unit, @NotNull OrderType ability);

    /**
     * Sets the ticks until a unit may use an ability again, such as a cooldown that several abilities share. Changes nothing for an ability the
     * unit's type does not list.
     *
     * @param unit    the unit
     * @param ability the ability order type
     * @param ticks   the ticks, {@code 0} for an ability that is ready at once
     */
    void setCooldown(@NotNull Unit unit, @NotNull OrderType ability, int ticks);
}

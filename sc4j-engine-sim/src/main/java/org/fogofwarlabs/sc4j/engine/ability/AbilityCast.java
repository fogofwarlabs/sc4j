package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads one use of an ability for its effect ({@link AbilityEffect}): the caster, the ability order type and the target. The
 * {@link StandardAbilitySystem} reuses its casts for every check and use; an effect keeps no reference to one.
 */
public final class AbilityCast {
    private final @NotNull Game game;
    private final @NotNull StandardAbilitySystem abilities;

    private @Nullable Unit caster;
    private @Nullable OrderType ability;
    private final @NotNull MutableOrderTarget target;

    /**
     * Creates an {@link AbilityCast} instance that is not set.
     *
     * @param game      the game
     * @param abilities the ability system that reads the target filters
     */
    AbilityCast(@NotNull Game game, @NotNull StandardAbilitySystem abilities) {
        this.game      = game;
        this.abilities = abilities;

        this.caster  = null;
        this.ability = null;
        this.target  = new MutableOrderTarget();
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the unit that uses the ability
     * @throws IllegalStateException if the cast is not set
     */
    public @NotNull Unit getCaster() {
        Unit set = this.caster;

        if (set == null) {
            throw Exceptions.newIllegalStateException("The ability cast is not set.");
        }

        return set;
    }

    /**
     * @return the ability order type
     * @throws IllegalStateException if the cast is not set
     */
    public @NotNull OrderType getAbility() {
        OrderType set = this.ability;

        if (set == null) {
            throw Exceptions.newIllegalStateException("The ability cast is not set.");
        }

        return set;
    }

    /**
     * @return what the ability is aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     */
    public @NotNull OrderTarget getTarget() {
        return this.target;
    }

    /**
     * @return the x coordinate of the target point, the target unit's position, or the caster's position for no target
     * @throws IllegalStateException if the cast is not set
     */
    public int getTargetX() {
        return this.target.isNone() ? this.getCaster().getPositionX() : this.target.getX();
    }

    /**
     * @return the y coordinate of the target point, the target unit's position, or the caster's position for no target
     * @throws IllegalStateException if the cast is not set
     */
    public int getTargetY() {
        return this.target.isNone() ? this.getCaster().getPositionY() : this.target.getY();
    }


    /**
     * Checks whether the ability takes effect on a unit: the unit is in the game on the map and the ability's target filter
     * ({@link OrderProperties#TARGETS}) selects it, seen from the caster's owner.
     *
     * @param unit the unit
     * @return {@code true} if the ability takes effect on the unit, {@code false} otherwise
     * @throws IllegalStateException if the cast is not set
     */
    public boolean affects(@NotNull Unit unit) {
        return this.abilities.isSelected(this.getCaster(), this.getAbility(), unit);
    }

    /**
     * Sets what the cast is about, with the target as the target kind of the ability keeps it: nothing for {@link OrderTargetKind#NONE}, the
     * point for {@link OrderTargetKind#POINT}, else the whole target; the operand stays.
     *
     * @param caster     the unit that uses the ability
     * @param ability    the ability order type
     * @param targetKind the target kind of the ability
     * @param target     what the ability is aimed at; the cast keeps a copy
     * @return this instance for chaining
     */
    @NotNull AbilityCast set(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTargetKind targetKind, @NotNull OrderTarget target) {
        this.caster  = caster;
        this.ability = ability;

        switch (targetKind) {
            case NONE -> this.target.setNone().setOperand(target.findOperand());
            case POINT -> this.target.setPoint(target.getX(), target.getY()).setOperand(target.findOperand());
            case UNIT, POINT_OR_UNIT -> this.target.set(target);
        }

        return this;
    }
}

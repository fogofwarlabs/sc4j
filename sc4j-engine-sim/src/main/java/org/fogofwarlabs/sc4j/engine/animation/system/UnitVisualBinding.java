package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds the units to the animation system, the engine default: a unit shows the visual of its unit type ({@link UnitProperties#VISUAL}) and
 * plays, in this order of precedence, {@link AnimationKind#DEATH} while it is dying ({@link UnitLifecycleState#DYING}),
 * {@link AnimationKind#CONSTRUCT} while it is under construction, {@link AnimationKind#ATTACK} while the target unit of its order is one it can
 * attack in its range, {@link AnimationKind#WALK} while it moves (its current speed is above {@code 0}) and {@link AnimationKind#IDLE} otherwise.
 * A game without combat system has no attacking units, one without movement system no walking units. A removed unit
 * ({@link UnitLifecycleState#REMOVED}) shows nothing.
 */
public final class UnitVisualBinding implements VisualBinding<Unit> {
    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable MovementSystem movement;
    private @Nullable CombatSystem combat;
    private @Nullable OrderSystem orders;

    /**
     * Creates a {@link UnitVisualBinding} instance; it binds nothing until it is attached.
     */
    public UnitVisualBinding() {
        this.unitTypes = null;
        this.movement  = null;
        this.combat    = null;
        this.orders    = null;
    }

    /**
     * @return the entity kind the binding animates, {@link Unit#KIND}
     */
    @Override
    public @NotNull EntityKind<Unit> getKind() {
        return Unit.KIND;
    }


    /**
     * Resolves what the binding uses from the game. The animation system calls it once, when it is attached.
     * <p>
     * Takes the unit type table, the order system, and the movement and combat systems if the game has them.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.unitTypes = game.getContent().getTable(UnitType.KIND);
        this.movement  = game.findSystem(MovementSystem.KEY);
        this.combat    = game.findSystem(CombatSystem.KEY);
        this.orders    = game.getSystem(OrderSystem.KEY);
    }

    /**
     * Finds the visual type an entity shows, usually the one its type names.
     * <p>
     * Returns the visual of the unit's type.
     *
     * @param unit the allocated unit
     * @return the visual type, or {@code null} for a unit without type, without visual or removed
     * @throws IllegalStateException if the binding is not attached
     */
    @Override
    public @Nullable VisualType findVisualType(@NotNull Unit unit) {
        TypeTable<UnitType> attachedUnitTypes = this.unitTypes;
        UnitType type = unit.getType();

        if (attachedUnitTypes == null) {
            throw Exceptions.newIllegalStateException("The unit visual binding is not attached.");
        }

        if (type == null || unit.getLifecycleState() == UnitLifecycleState.REMOVED) {
            return null;
        }

        return attachedUnitTypes.get(UnitProperties.VISUAL, type);
    }

    /**
     * Selects the animation an entity plays from what it does. The system starts it when it differs from the running one, and plays
     * {@link AnimationKind#IDLE} instead of an animation its set does not have.
     * <p>
     * Selects as the class description says.
     *
     * @param unit the allocated unit with a visual
     * @return the kind
     */
    @Override
    public @NotNull AnimationKind selectAnimation(@NotNull Unit unit) {
        if (unit.getLifecycleState() == UnitLifecycleState.DYING) {
            return AnimationKind.DEATH;
        }

        if (unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
            return AnimationKind.CONSTRUCT;
        }

        if (this.isAttacking(unit)) {
            return AnimationKind.ATTACK;
        }

        MovementSystem attachedMovement = this.movement;
        MotionState motion = attachedMovement != null ? attachedMovement.getMotionState() : null;

        return motion != null && motion.getCurrentSpeed(unit) > 0 ? AnimationKind.WALK : AnimationKind.IDLE;
    }

    private boolean isAttacking(@NotNull Unit unit) {
        CombatSystem attachedCombat = this.combat;
        OrderSystem attachedOrders = this.orders;

        if (attachedCombat == null || attachedOrders == null) {
            return false;
        }

        Unit target = attachedOrders.getOrderTargetUnit(unit);

        return target != null && target.getType() != null && attachedCombat.canAttack(unit, target) && attachedCombat.isInRange(unit, target);
    }
}

package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.WeaponFiredEvent;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds the units to the animation system, the engine default: a unit shows the visual of its unit type ({@link UnitProperties#VISUAL}) and
 * plays, by precedence, {@link AnimationKind#DEATH} while dying ({@link UnitLifecycleState#DYING}), {@link AnimationKind#CONSTRUCT} while
 * under construction, {@link AnimationKind#ATTACK} while its order target is attackable and in range, {@link AnimationKind#WALK} while its
 * current speed is above {@code 0}, and {@link AnimationKind#IDLE} otherwise. Attack needs a combat system and walk a movement system. A
 * removed unit ({@link UnitLifecycleState#REMOVED}) shows nothing.
 * <p>
 * A binding created with an attack time plays the attack only for that many ticks after each shot of the unit ({@link WeaponFiredEvent}) and
 * stands between its shots; it keeps the tick of each unit's last shot in a unit column. A game changes the visual or the precedence by
 * overriding {@link #findVisualType} or {@link #selectAnimation}, and the attack time of a unit by overriding {@link #getAttackTime}.
 */
public class UnitVisualBinding implements VisualBinding<Unit> {
    /**
     * The attack time of a binding that plays the attack while the target is in range.
     */
    public static final int NO_ATTACK_TIME = 0;

    private static final @NotNull String SHOT_TICK_NAME = "visual.shot-tick";
    private static final int NO_SHOT_TICK = -1;

    private final int attackTime;
    private final @NotNull ColumnKey<IntColumn> shotTickKey;

    private @Nullable Game game;
    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable MovementSystem movement;
    private @Nullable CombatSystem combat;
    private @Nullable OrderSystem orders;
    private @Nullable IntColumn shotTicks;

    /**
     * Creates a {@link UnitVisualBinding} instance that plays the attack while the target is in range. It binds nothing until it is attached.
     */
    public UnitVisualBinding() {
        this(NO_ATTACK_TIME);
    }

    /**
     * Creates a {@link UnitVisualBinding} instance. It binds nothing until it is attached.
     *
     * @param attackTime the number of ticks a unit plays the attack after a shot, or {@link #NO_ATTACK_TIME} to play it while the target is in range
     * @throws IllegalArgumentException if the attack time is negative
     */
    public UnitVisualBinding(int attackTime) {
        if (attackTime < 0) {
            throw Exceptions.newIllegalArgumentException("The attack time must not be negative: {0}", attackTime);
        }

        this.attackTime  = attackTime;
        this.shotTickKey = ColumnKey.ofInt(SHOT_TICK_NAME, NO_SHOT_TICK, ColumnReset.ON_ALLOCATE);

        this.game      = null;
        this.unitTypes = null;
        this.movement  = null;
        this.combat    = null;
        this.orders    = null;
        this.shotTicks = null;
    }

    /**
     * @return the entity kind the binding animates, {@link Unit#KIND}
     */
    @Override
    public @NotNull EntityKind<Unit> getKind() {
        return Unit.KIND;
    }

    /**
     * Returns the number of ticks a unit plays the attack after a shot. Asked only by a binding created with an attack time.
     *
     * @param unit the attacking unit
     * @return the ticks, or {@link #NO_ATTACK_TIME} to play the attack while the target is in range
     * @implSpec Returns the attack time the binding was created with.
     */
    public int getAttackTime(@NotNull Unit unit) {
        return this.attackTime;
    }


    /**
     * Declares the columns the binding keeps per entity of its kind, after the visual columns. Called once per game, before the pools exist,
     * for a kind the game has a pool of.
     * <p>
     * Declares the tick of each unit's last shot if the binding was created with an attack time.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        if (this.attackTime != NO_ATTACK_TIME) {
            registrar.addColumn(Unit.KIND, this.shotTickKey);
        }
    }

    /**
     * Resolves what the binding uses from the game. Called once when the animation system is attached.
     * <p>
     * Takes the unit type table, the order system, and the movement and combat systems if the game has them. A binding created with an attack
     * time also takes its shot column and listens to {@link WeaponFiredEvent}.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.game      = game;
        this.unitTypes = game.getContent().getTable(UnitType.KIND);
        this.movement  = game.findSystem(MovementSystem.KEY);
        this.combat    = game.findSystem(CombatSystem.KEY);
        this.orders    = game.getSystem(OrderSystem.KEY);

        if (this.attackTime != NO_ATTACK_TIME) {
            this.shotTicks = game.getPool(Unit.KIND).getColumn(this.shotTickKey);

            game.getEvents().addListener(WeaponFiredEvent.TYPE, this::onWeaponFired);
        }
    }

    /**
     * Selects what an entity shows: its visual type, usually the one its type names, and the animation it plays. The selection comes reset (no
     * visual type, no animation kind, no restart); an entity left without visual type shows nothing and plays no animation.
     * <p>
     * Selects the visual of {@link #findVisualType} and, for a unit with a visual, the animation of {@link #selectAnimation}.
     *
     * @param unit      the allocated or retired unit
     * @param selection receives the visual type and the animation kind
     * @throws IllegalStateException if the binding is not attached
     */
    @Override
    public void bind(@NotNull Unit unit, @NotNull VisualSelection selection) {
        VisualType visual = this.findVisualType(unit);

        if (visual == null) {
            return;
        }

        selection.setVisualType(visual);
        selection.setAnimationKind(this.selectAnimation(unit));
    }

    /**
     * Finds the visual type a unit shows: the visual of the unit's type.
     *
     * @param unit the allocated or retired unit
     * @return the visual type, or {@code null} for a unit without type, without visual or removed
     * @throws IllegalStateException if the binding is not attached
     */
    public @Nullable VisualType findVisualType(@NotNull Unit unit) {
        TypeTable<UnitType> attachedUnitTypes = this.unitTypes;
        UnitType type = unit.findType();

        if (attachedUnitTypes == null) {
            throw Exceptions.newIllegalStateException("The unit visual binding is not attached.");
        }

        if (type == null || unit.getLifecycleState() == UnitLifecycleState.REMOVED) {
            return null;
        }

        return attachedUnitTypes.get(UnitProperties.VISUAL, type);
    }

    /**
     * Selects the animation a unit with a visual plays, by the precedence of the class description. The system starts it when it differs from
     * the running one, and plays {@link AnimationKind#IDLE} when the unit's set lacks it.
     *
     * @param unit the allocated or retired unit with a visual
     * @return the kind
     */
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
        MotionState motion = attachedMovement != null ? attachedMovement.findMotionState() : null;

        return motion != null && motion.getCurrentSpeed(unit) > 0 ? AnimationKind.WALK : AnimationKind.IDLE;
    }

    private boolean isAttacking(@NotNull Unit unit) {
        CombatSystem attachedCombat = this.combat;
        OrderSystem attachedOrders = this.orders;

        if (attachedCombat == null || attachedOrders == null) {
            return false;
        }

        Unit target = attachedOrders.findOrderTargetUnit(unit);

        if (target == null || target.findType() == null || !attachedCombat.canAttack(unit, target) || !attachedCombat.isInRange(unit, target)) {
            return false;
        }

        return this.isFiring(unit);
    }

    /**
     * Checks whether a unit in range of its target shows the attack: always without recorded shots or attack time, else for the attack time
     * after its last shot.
     */
    private boolean isFiring(@NotNull Unit unit) {
        IntColumn attachedShotTicks = this.shotTicks;
        Game attachedGame = this.game;

        if (attachedShotTicks == null || attachedGame == null) {
            return true;
        }

        int unitAttackTime = this.getAttackTime(unit);
        int shotTick = attachedShotTicks.get(unit.getIndex());

        return unitAttackTime == NO_ATTACK_TIME || shotTick != NO_SHOT_TICK && attachedGame.getTick() - shotTick < unitAttackTime;
    }

    private void onWeaponFired(@NotNull WeaponFiredEvent event) {
        IntColumn attachedShotTicks = this.shotTicks;
        Game attachedGame = this.game;

        if (attachedShotTicks != null && attachedGame != null) {
            attachedShotTicks.set(event.getAttackerUnit().getIndex(), attachedGame.getTick());
        }
    }
}

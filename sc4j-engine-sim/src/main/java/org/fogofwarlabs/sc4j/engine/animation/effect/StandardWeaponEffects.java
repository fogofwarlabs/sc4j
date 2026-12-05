package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.WeaponFire;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fires the weapons of animated units at the target unit of their order, the engine default {@link WeaponEffects}: the combat system fires the
 * named mount ({@link WeaponFire#fireWeapon(Unit, int, Unit)}), which checks the mount's cooldown, its weapon's target filter and range in one
 * place and launches the weapon's projectile or hits at once. An animated entity that is no unit, a unit that is no longer in the game (a dying
 * unit), a unit without a target unit, and a game without combat system fire nothing.
 */
public final class StandardWeaponEffects implements WeaponEffects {
    private @Nullable CombatSystem combat;
    private @Nullable OrderSystem orders;

    /**
     * Creates a {@link StandardWeaponEffects} instance; it fires nothing until it is attached.
     */
    public StandardWeaponEffects() {
        this.combat = null;
        this.orders = null;
    }


    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached.
     * <p>
     * Takes the combat system if the game has one, and the order system.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.combat = game.findSystem(CombatSystem.KEY);
        this.orders = game.getSystem(OrderSystem.KEY);
    }

    /**
     * Fires a weapon of the unit an animated entity shows.
     * <p>
     * Fires the mount at the unit's order target through the combat system, as the class description says.
     *
     * @param animated   the animated entity
     * @param mountIndex the index of the weapon mount among the unit's mounts ({@code UnitProperties.WEAPONS}), {@code 0} for its first mount
     */
    @Override
    public void fireWeapon(@NotNull Animated animated, int mountIndex) {
        CombatSystem attachedCombat = this.combat;
        OrderSystem attachedOrders = this.orders;

        if (!(animated.getEntity() instanceof Unit unit) || !unit.isInGame() || attachedCombat == null || attachedOrders == null) {
            return;
        }

        Unit target = attachedOrders.getOrderTargetUnit(unit);

        if (target != null) {
            attachedCombat.fireWeapon(unit, mountIndex, target);
        }
    }
}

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
 * Fires the weapons of animated units at the target unit of their order through the combat system
 * ({@link WeaponFire#fireWeapon(Unit, int, Unit)}), the engine default {@link WeaponEffects}. Fires nothing for an entity that is no unit, a
 * unit that is not in the game or has no target unit, or a game without combat system.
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
     * Resolves what the service uses from the game. Called once when the animation system is attached.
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
     * Fires the mount at the unit's order target through the combat system.
     *
     * @param animated   the animated entity
     * @param mountIndex the index of the weapon mount among the unit's mounts ({@code UnitProperties.WEAPONS})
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

package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.WeaponFire;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Fires the weapons of animated units at the target unit of their order through the combat system ({@link WeaponFire#fireWeapon}), the engine
 * default {@link WeaponEffects}. Fires nothing for an entity that is no unit, a unit that is not in the game, has no target unit or no mount of
 * the index ({@link WeaponFire#getMounts}), or a game without combat system.
 */
public class StandardWeaponEffects implements WeaponEffects {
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
     * Fires the mount of the index among the unit's mounts in the combat system at the unit's order target.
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

        Unit target = attachedOrders.findOrderTargetUnit(unit);
        List<WeaponMount> mounts = attachedCombat.getMounts(unit);

        if (target != null && mountIndex < mounts.size()) {
            attachedCombat.fireWeapon(unit, mounts.get(mountIndex), target);
        }
    }
}

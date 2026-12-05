package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the player's input into commands: a key binding or a button of the command card runs an action, which submits commands for the
 * selected units through the issuer ({@link CommandIssuer#submit}). A targeted action first waits for the player to point at its target.
 * An action that costs something states its cost ({@link #getCost}, {@link #getCapacityCost}) and why it cannot run now ({@link #findRefusal}): the
 * verdict of the game's rules ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}), never a check of its own; the issuer does not run a
 * refused action, and the command card shows it disabled. An action that may run but whose result will wait says why ({@link #findWarning}), for
 * example a unit queued without the capacity it needs.
 */
public interface CommandAction {
    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    boolean isTargeted();

    /**
     * Finds the building whose site the action waits for, so that the screen shows its footprint under the pointer while the action waits. The
     * default places nothing.
     *
     * @return the building type, or {@code null} if the action places no building
     */
    default @Nullable UnitType findPlacementType() {
        return null;
    }

    /**
     * Finds the unit that would place the building whose site the action waits for, so that the screen checks the site with it as the builder
     * ({@link org.fogofwarlabs.sc4j.engine.production.PlacementRules#checkSite}) and shows the footprint that comes with the site. The default
     * names none.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the builder, or {@code null} if the action names none
     */
    default @Nullable Unit findPlacementBuilder(@NotNull CommandIssuer issuer) {
        return null;
    }

    /**
     * Finds the order the action issues, so that the screen shows its cursor while the action waits for its target. The default issues no
     * order.
     *
     * @return the order type, or {@code null} if the action issues no order
     */
    default @Nullable OrderType findOrderType() {
        return null;
    }

    /**
     * Submits the action's commands. A targeted action is still the waiting action of the issuer's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     *
     * @param issuer the issuer: the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if the action took the target (or ran without one), {@code false} if it refused the target
     */
    boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued);

    /**
     * Returns the resources the action spends. The default spends none.
     *
     * @return the cost
     */
    default @NotNull ResourceCost getCost() {
        return ResourceCost.NONE;
    }

    /**
     * Returns the capacity of each kind the action's unit uses. The default uses none.
     *
     * @return the capacity amounts
     */
    default @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return TypeAmounts.empty();
    }

    /**
     * Finds why the action cannot run now for the issuer's player and selection, for example a missing requirement or resource: the verdict
     * of the game's rules. The default is never refused.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    default @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return null;
    }

    /**
     * Finds why the result of the action, which may run now, will wait, for example the missing capacity of a unit that a production queues
     * without holding the capacity first: the verdict of the game's rules. The command card shows it in the button's tooltip. The default never
     * warns.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the refused verdict of the wait, or {@code null} if the result will not wait
     */
    default @Nullable ActionVerdict findWarning(@NotNull CommandIssuer issuer) {
        return null;
    }
}

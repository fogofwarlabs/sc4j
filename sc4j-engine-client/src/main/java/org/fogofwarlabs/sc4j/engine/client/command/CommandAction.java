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
 * An action a key binding or a command card button runs; it submits commands for the selected units through {@link CommandIssuer#submit}.
 * A targeted action first waits for the player to point at its target.
 * <p>
 * Refusals ({@link #findRefusal}) and warnings ({@link #findWarning}) are verdicts of the game's rules
 * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}). The issuer does not run a refused action.
 */
public interface CommandAction {
    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    boolean isTargeted();

    /**
     * Finds the building type the action places at its target. The default returns {@code null}.
     *
     * @return the building type, or {@code null} if the action places no building
     */
    default @Nullable UnitType findPlacementType() {
        return null;
    }

    /**
     * Finds the unit that places the action's building, the builder of the site check
     * ({@link org.fogofwarlabs.sc4j.engine.production.PlacementRules#checkSite}). The default returns {@code null}.
     *
     * @param issuer the issuer with the local player and the selection
     * @return the builder, or {@code null} if the action names none
     */
    default @Nullable Unit findPlacementBuilder(@NotNull CommandIssuer issuer) {
        return null;
    }

    /**
     * Finds the order type the action issues. The default returns {@code null}.
     *
     * @return the order type, or {@code null} if the action issues no order
     */
    default @Nullable OrderType findOrderType() {
        return null;
    }

    /**
     * Submits the action's commands. A targeted action stays the pending action of the issuer's {@link TargetingMode} while it is issued; if it
     * refuses the target, it keeps waiting for another.
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action took the target or ran without one, {@code false} if it refused the target
     */
    boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued);

    /**
     * Returns the resources the action spends. The default returns {@link ResourceCost#NONE}.
     *
     * @return the cost
     */
    default @NotNull ResourceCost getCost() {
        return ResourceCost.NONE;
    }

    /**
     * Returns the capacity of each kind the action's unit uses. The default returns empty amounts.
     *
     * @return the capacity amounts
     */
    default @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return TypeAmounts.empty();
    }

    /**
     * Finds why the action cannot run for the issuer's player and selection. The default returns {@code null}.
     *
     * @param issuer the issuer with the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    default @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return null;
    }

    /**
     * Finds why the result of the action, which may run, will wait, for example a queued unit without the capacity it needs. The default returns
     * {@code null}.
     *
     * @param issuer the issuer with the local player and the selection
     * @return the verdict of the wait, or {@code null} if the result will not wait
     */
    default @Nullable ActionVerdict findWarning(@NotNull CommandIssuer issuer) {
        return null;
    }
}

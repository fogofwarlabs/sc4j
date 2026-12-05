package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the selected unit an action runs with, and why none may, from one check of the game's rules per unit: the shared search of the actions
 * that act through one selected unit (training, construction, research).
 */
final class ActorCheckUtils {
    /**
     * Checks one action of a player with one acting unit through the game's rules.
     */
    @FunctionalInterface
    interface ActorCheck {
        /**
         * Checks the action.
         *
         * @param player the player
         * @param unit   the acting unit
         * @return the verdict of the game's rules
         */
        @NotNull ActionVerdict check(@NotNull Player player, @NotNull Unit unit);
    }

    /**
     * Finds the first selected unit of the issuer's player the action may run with now.
     *
     * @param issuer the issuer: the local player and the selection
     * @param check  the check of the action
     * @return the unit, or {@code null} if no selected unit may run it or the issuer has no player
     */
    static @Nullable Unit findActor(@NotNull CommandIssuer issuer, @NotNull ActorCheck check) {
        Player player = issuer.getPlayer();

        if (player == null) {
            return null;
        }

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (unit.getOwner() == player && unit.getType() != null && check.check(player, unit).isAllowed()) {
                return unit;
            }
        }

        return null;
    }

    /**
     * Finds why the action may not run with any selected unit of the issuer's player: the verdict of the first selected unit that may run
     * it later ({@link ActionVerdict#isAttainable}), else of the first selected unit of the player.
     *
     * @param issuer the issuer: the local player and the selection
     * @param check  the check of the action
     * @return the refused verdict, or {@code null} if a selected unit may run the action now or the player has no selected unit
     */
    static @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer, @NotNull ActorCheck check) {
        Player player = issuer.getPlayer();

        if (player == null) {
            return null;
        }

        ActionVerdict attainable = null;
        ActionVerdict first = null;

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (unit.getOwner() != player || unit.getType() == null) {
                continue;
            }

            ActionVerdict verdict = check.check(player, unit);

            if (verdict.isAllowed()) {
                return null;
            }

            if (attainable == null && verdict.isAttainable()) {
                attainable = verdict;
            }

            first = first != null ? first : verdict;
        }

        return attainable != null ? attainable : first;
    }

    private ActorCheckUtils() {
    }
}

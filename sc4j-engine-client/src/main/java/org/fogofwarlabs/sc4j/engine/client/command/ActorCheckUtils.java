package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the selected unit an action runs with, or the verdict why none may, for actions that act through one selected unit.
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
     * Finds the first selected unit of the issuer's player the action may run with.
     *
     * @param issuer the issuer with the local player and the selection
     * @param check  the check of the action
     * @return the unit, or {@code null} if no selected unit may run it or the issuer has no player
     */
    static @Nullable Unit findActor(@NotNull CommandIssuer issuer, @NotNull ActorCheck check) {
        Player player = issuer.findPlayer();

        if (player == null) {
            return null;
        }

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (unit.findOwner() == player && unit.findType() != null && check.check(player, unit).isAllowed()) {
                return unit;
            }
        }

        return null;
    }

    /**
     * Finds why the action may not run with any selected unit of the issuer's player. Returns the verdict of the first selected unit that may
     * run it later ({@link ActionVerdict#isAttainable}), else that of the first selected unit of the player.
     *
     * @param issuer the issuer with the local player and the selection
     * @param check  the check of the action
     * @return the refused verdict, or {@code null} if a selected unit may run the action, the issuer has no player or the player has no selected unit
     */
    static @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer, @NotNull ActorCheck check) {
        Player player = issuer.findPlayer();

        if (player == null) {
            return null;
        }

        ActionVerdict attainable = null;
        ActionVerdict first = null;

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (unit.findOwner() != player || unit.findType() == null) {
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

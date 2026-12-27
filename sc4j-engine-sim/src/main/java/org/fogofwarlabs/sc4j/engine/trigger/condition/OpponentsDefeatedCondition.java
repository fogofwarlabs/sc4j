package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when every selected player has enemies ({@link PlayerRelations#getEnemies}) and each of them has the outcome
 * {@link PlayerOutcome#DEFEAT} in the {@link GameOutcome}. It does not hold when the player selector names no player of the game.
 */
public final class OpponentsDefeatedCondition implements TriggerCondition {
    private static boolean areEnemiesDefeated(@NotNull Game game, @NotNull Player player) {
        PlayerSet enemies = game.getRelations().getEnemies(player);
        GameOutcome outcome = game.getOutcome();

        for (int index = enemies.findNextIndex(0); index >= 0; index = enemies.findNextIndex(index + 1)) {
            if (outcome.getOutcome(game.getPlayer(index)) != PlayerOutcome.DEFEAT) {
                return false;
            }
        }

        return !enemies.isEmpty();
    }


    private final @NotNull PlayerSelector player;

    /**
     * Creates an {@link OpponentsDefeatedCondition} instance.
     *
     * @param player the players whose opponents are looked at
     */
    public OpponentsDefeatedCondition(@NotNull PlayerSelector player) {
        this.player = player;
    }

    /**
     * @return the players whose opponents are looked at
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Checks the outcome of every enemy of each selected player.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        Game game = context.getGame();
        boolean selected = false;

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player winner = game.getPlayer(index);

            if (!this.player.selects(context, winner)) {
                continue;
            }

            if (!areEnemiesDefeated(game, winner)) {
                return false;
            }

            selected = true;
        }

        return selected;
    }
}

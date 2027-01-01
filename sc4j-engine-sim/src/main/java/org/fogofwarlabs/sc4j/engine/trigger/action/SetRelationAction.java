package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Sets the directed relation of each selected player towards each other selected player ({@link PlayerRelations#setRelation}). The relations of
 * the player whose triggers run are set last: {@link PlayerSelector#ALLIES} and {@link PlayerSelector#ENEMIES} name the same players for every
 * pair. It does nothing when a player selector names no player of the game or both name only the same player, and always finishes.
 */
public final class SetRelationAction implements TriggerAction {
    private final @NotNull PlayerSelector player;
    private final @NotNull PlayerSelector otherPlayer;
    private final @NotNull PlayerRelation relation;

    /**
     * Creates a {@link SetRelationAction} instance.
     *
     * @param player      the players whose relations change
     * @param otherPlayer the players the relations are towards
     * @param relation    the relation
     */
    public SetRelationAction(@NotNull PlayerSelector player, @NotNull PlayerSelector otherPlayer, @NotNull PlayerRelation relation) {
        this.player      = player;
        this.otherPlayer = otherPlayer;
        this.relation    = relation;
    }

    /**
     * @return the players whose relations change
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the players the relations are towards
     */
    public @NotNull PlayerSelector getOtherPlayer() {
        return this.otherPlayer;
    }

    /**
     * @return the relation
     */
    public @NotNull PlayerRelation getRelation() {
        return this.relation;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Sets the relation of every pair of two different selected players, first those of the other players in slot order.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Game game = context.getGame();
        Player current = context.findCurrentPlayer();

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player changed = game.getPlayer(index);

            if (changed != current) {
                this.setRelations(context, changed);
            }
        }

        if (current != null) {
            this.setRelations(context, current);
        }

        return true;
    }

    /**
     * Sets the relations of a player towards the other selected players if the player is selected.
     */
    private void setRelations(@NotNull TriggerContext context, @NotNull Player changed) {
        Game game = context.getGame();

        if (!this.player.selects(context, changed)) {
            return;
        }

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player other = game.getPlayer(index);

            if (other != changed && this.otherPlayer.selects(context, other)) {
                game.getRelations().setRelation(changed, other, this.relation);
            }
        }
    }
}

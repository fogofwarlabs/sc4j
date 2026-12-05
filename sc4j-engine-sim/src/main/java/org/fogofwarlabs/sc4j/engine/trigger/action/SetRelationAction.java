package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Sets how one player treats another ({@link PlayerRelations#setRelation}), such as an alliance a mission makes or breaks. The relation is
 * directed; a mutual alliance sets both directions. It does nothing when a player selector names no player of the game or both name the same
 * player, and always finishes.
 */
public final class SetRelationAction implements TriggerAction {
    private final @NotNull PlayerSelector player;
    private final @NotNull PlayerSelector otherPlayer;
    private final @NotNull PlayerRelation relation;

    /**
     * Creates a {@link SetRelationAction} instance.
     *
     * @param player      the player whose relation changes
     * @param otherPlayer the player the relation is towards
     * @param relation    the relation
     */
    public SetRelationAction(@NotNull PlayerSelector player, @NotNull PlayerSelector otherPlayer, @NotNull PlayerRelation relation) {
        this.player      = player;
        this.otherPlayer = otherPlayer;
        this.relation    = relation;
    }

    /**
     * @return the player whose relation changes
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the player the relation is towards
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
     * Sets the relation of the player towards the other player.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Player resolved = this.player.resolve(context);
        Player other = this.otherPlayer.resolve(context);

        if (resolved != null && other != null && resolved != other) {
            context.getGame().getRelations().setRelation(resolved, other, this.relation);
        }

        return true;
    }
}

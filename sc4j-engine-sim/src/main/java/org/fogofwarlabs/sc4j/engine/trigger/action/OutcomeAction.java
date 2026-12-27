package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Decides the outcome of each selected player ({@link GameOutcome#decide}); an already decided player keeps its outcome. It does nothing when the
 * player selector names no player of the game, and always finishes.
 */
public final class OutcomeAction implements TriggerAction {
    private final @NotNull PlayerSelector player;
    private final @NotNull PlayerOutcome outcome;

    /**
     * Creates an {@link OutcomeAction} instance.
     *
     * @param player  the players decided about
     * @param outcome the outcome, {@link PlayerOutcome#VICTORY}, {@link PlayerOutcome#DEFEAT} or {@link PlayerOutcome#DRAW}
     */
    public OutcomeAction(@NotNull PlayerSelector player, @NotNull PlayerOutcome outcome) {
        this.player  = player;
        this.outcome = outcome;
    }

    /**
     * @return the players decided about
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the outcome
     */
    public @NotNull PlayerOutcome getOutcome() {
        return this.outcome;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Decides the outcome of each selected player.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Game game = context.getGame();

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player decided = game.getPlayer(index);

            if (this.player.selects(context, decided)) {
                game.getOutcome().decide(decided, this.outcome);
            }
        }

        return true;
    }
}

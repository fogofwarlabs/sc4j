package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The context of a condition or action a test evaluates outside a trigger system: a game, the current player and timers of its own.
 */
public final class TriggerTestContext implements TriggerContext {
    private static final int TIMER_COUNT = 2;

    private final @NotNull Game game;
    private final @Nullable Player currentPlayer;
    private final @NotNull TriggerTimers timers;

    /**
     * Creates a {@link TriggerTestContext} instance.
     *
     * @param game          the game
     * @param currentPlayer the player whose triggers run, or {@code null} for none
     */
    public TriggerTestContext(@NotNull Game game, @Nullable Player currentPlayer) {
        this.game          = game;
        this.currentPlayer = currentPlayer;
        this.timers        = new StandardTriggerTimers(TIMER_COUNT);
    }

    @Override
    public @NotNull Game getGame() {
        return this.game;
    }

    @Override
    public @Nullable Player findCurrentPlayer() {
        return this.currentPlayer;
    }


    @Override
    public @NotNull TriggerTimers findTimers() {
        return this.timers;
    }

    /**
     * Executes an action as the action of a trigger of the first player.
     *
     * @param action the action
     * @return {@code true} if the action finished, {@code false} otherwise
     */
    public boolean execute(@NotNull TriggerAction action) {
        return action.execute(this, new StandardRunningTrigger(new Trigger.Builder().addPlayer(0).build(), this.game.getPlayer(0)));
    }
}

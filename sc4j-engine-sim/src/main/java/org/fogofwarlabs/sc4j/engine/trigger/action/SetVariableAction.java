package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;

/**
 * Changes the value of a variable by an amount ({@link TriggerVariables}, {@link ValueOperation}): the value of the game, or the value of each
 * selected player for a variable each player has. It always finishes.
 */
public final class SetVariableAction implements TriggerAction {
    private final @NotNull PlayerSelector player;
    private final @NotNull TriggerVariable variable;
    private final @NotNull ValueOperation operation;
    private final int amount;

    /**
     * Creates a {@link SetVariableAction} instance.
     *
     * @param player    the players whose values change, not read for a variable of the game
     * @param variable  the variable
     * @param operation how the amount changes the value
     * @param amount    the amount
     */
    public SetVariableAction(@NotNull PlayerSelector player, @NotNull TriggerVariable variable, @NotNull ValueOperation operation, int amount) {
        this.player    = player;
        this.variable  = variable;
        this.operation = operation;
        this.amount    = amount;
    }

    /**
     * @return the players whose values change, not read for a variable of the game
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the variable
     */
    public @NotNull TriggerVariable getVariable() {
        return this.variable;
    }

    /**
     * @return how the amount changes the value
     */
    public @NotNull ValueOperation getOperation() {
        return this.operation;
    }

    /**
     * @return the amount
     */
    public int getAmount() {
        return this.amount;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Changes the value of the game or of each selected player.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Game game = context.getGame();
        TriggerVariables variables = game.getSystem(TriggerVariables.KEY);

        if (this.variable.getScope() == TriggerVariableScope.GAME) {
            variables.set(this.variable, this.operation.apply(variables.get(this.variable), this.amount));

            return true;
        }

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player owner = game.getPlayer(index);

            if (this.player.selects(context, owner)) {
                variables.set(owner, this.variable, this.operation.apply(variables.get(owner, this.variable), this.amount));
            }
        }

        return true;
    }
}

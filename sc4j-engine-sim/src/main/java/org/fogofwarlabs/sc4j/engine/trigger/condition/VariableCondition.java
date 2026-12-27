package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when the value of a variable ({@link TriggerVariables}) compares with an amount. A variable of the game has one value; of a variable
 * each player has, the condition compares the sum of the selected players' values, held within the {@code int} range, and does not hold when
 * the player selector names no player of the game.
 */
public final class VariableCondition implements TriggerCondition {
    private final @NotNull PlayerSelector player;
    private final @NotNull TriggerVariable variable;
    private final @NotNull Comparison comparison;
    private final int amount;

    /**
     * Creates a {@link VariableCondition} instance.
     *
     * @param player     the players whose values are looked at, not read for a variable of the game
     * @param variable   the variable
     * @param comparison how the value compares with the amount
     * @param amount     the amount
     */
    public VariableCondition(@NotNull PlayerSelector player, @NotNull TriggerVariable variable, @NotNull Comparison comparison, int amount) {
        this.player     = player;
        this.variable   = variable;
        this.comparison = comparison;
        this.amount     = amount;
    }

    /**
     * @return the players whose values are looked at, not read for a variable of the game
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
     * @return how the value compares with the amount
     */
    public @NotNull Comparison getComparison() {
        return this.comparison;
    }

    /**
     * @return the amount the value is compared with
     */
    public int getAmount() {
        return this.amount;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Compares the value of the variable with the amount.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        Game game = context.getGame();
        TriggerVariables variables = game.getSystem(TriggerVariables.KEY);

        if (this.variable.getScope() == TriggerVariableScope.GAME) {
            return this.comparison.test(variables.get(this.variable), this.amount);
        }

        boolean selected = false;
        long sum = 0;

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player owner = game.getPlayer(index);

            if (this.player.selects(context, owner)) {
                selected = true;
                sum += variables.get(owner, this.variable);
            }
        }

        return selected && this.comparison.test(Math.clamp(sum, Integer.MIN_VALUE, Integer.MAX_VALUE), this.amount);
    }
}

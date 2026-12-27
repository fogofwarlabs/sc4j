package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when the sum of the selected players' amounts of a resource kind ({@link EconomySystem#getAmount}), held within the {@code int} range,
 * compares with an amount. It does not hold when the player selector names no player of the game.
 */
public final class ResourceAmountCondition implements TriggerCondition {
    private final @NotNull PlayerSelector player;
    private final @NotNull ResourceKind resourceKind;
    private final @NotNull Comparison comparison;
    private final int amount;

    /**
     * Creates a {@link ResourceAmountCondition} instance.
     *
     * @param player       the players whose resources are looked at
     * @param resourceKind the resource kind
     * @param comparison   how the players' amount compares with the amount
     * @param amount       the amount
     */
    public ResourceAmountCondition(@NotNull PlayerSelector player, @NotNull ResourceKind resourceKind, @NotNull Comparison comparison, int amount) {
        this.player       = player;
        this.resourceKind = resourceKind;
        this.comparison   = comparison;
        this.amount       = amount;
    }

    /**
     * @return the players whose resources are looked at
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the resource kind
     */
    public @NotNull ResourceKind getResourceKind() {
        return this.resourceKind;
    }

    /**
     * @return how the players' amount compares with the amount
     */
    public @NotNull Comparison getComparison() {
        return this.comparison;
    }

    /**
     * @return the amount the players' amount is compared with
     */
    public int getAmount() {
        return this.amount;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Compares the sum of the players' amounts of the resource kind with the amount.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        Game game = context.getGame();
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        boolean selected = false;
        long sum = 0;

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player owner = game.getPlayer(index);

            if (this.player.selects(context, owner)) {
                selected = true;
                sum += economy.getAmount(owner, this.resourceKind);
            }
        }

        return selected && this.comparison.test(Math.clamp(sum, Integer.MIN_VALUE, Integer.MAX_VALUE), this.amount);
    }
}

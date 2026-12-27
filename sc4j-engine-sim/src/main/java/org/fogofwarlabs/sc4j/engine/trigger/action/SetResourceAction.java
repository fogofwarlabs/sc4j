package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;

/**
 * Changes each selected player's amount of a resource kind ({@link EconomySystem#setAmount}, {@link ValueOperation}), to {@code 0} at the least.
 * It does nothing when the player selector names no player of the game, and always finishes.
 */
public final class SetResourceAction implements TriggerAction {
    private final @NotNull PlayerSelector player;
    private final @NotNull ResourceKind resourceKind;
    private final @NotNull ValueOperation operation;
    private final int amount;

    /**
     * Creates a {@link SetResourceAction} instance.
     *
     * @param player       the players whose resources change
     * @param resourceKind the resource kind
     * @param operation    how the amount changes a player's amount
     * @param amount       the amount
     */
    public SetResourceAction(@NotNull PlayerSelector player, @NotNull ResourceKind resourceKind, @NotNull ValueOperation operation, int amount) {
        this.player       = player;
        this.resourceKind = resourceKind;
        this.operation    = operation;
        this.amount       = amount;
    }

    /**
     * @return the players whose resources change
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
     * @return how the amount changes a player's amount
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
     * Changes the amount of each selected player.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Game game = context.getGame();
        EconomySystem economy = game.getSystem(EconomySystem.KEY);

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player owner = game.getPlayer(index);

            if (this.player.selects(context, owner)) {
                int changed = this.operation.apply(economy.getAmount(owner, this.resourceKind), this.amount);

                economy.setAmount(owner, this.resourceKind, Math.max(0, changed));
            }
        }

        return true;
    }
}

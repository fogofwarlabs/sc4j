package org.fogofwarlabs.sc4j.example.client;

import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.example.order.PauseProductionCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Pauses or resumes the production queues of the selected producers. The action has no target and submits one {@link PauseProductionCommandType}
 * command for each selected unit of the local player that has a production queue.
 */
public final class PauseProductionAction implements CommandAction {
    private final @NotNull Game game;

    private final @NotNull PauseProductionCommandType commandType;
    private final boolean paused;

    private final @NotNull ProductionSystem production;

    /**
     * Creates a {@link PauseProductionAction} instance.
     *
     * @param game        the game the selected units belong to
     * @param commandType the pause command of the example's command stream
     * @param paused      whether the action pauses the queues, else it resumes them
     */
    public PauseProductionAction(@NotNull Game game, @NotNull PauseProductionCommandType commandType, boolean paused) {
        this.game = game;

        this.commandType = commandType;
        this.paused      = paused;

        this.production = game.getSystem(ProductionSystem.KEY);
    }

    /**
     * Checks whether a unit of a player is a producer the action pauses or resumes.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the player owns the unit and it has a production queue, {@code false} otherwise
     */
    public boolean isProducer(@NotNull Player player, @NotNull Unit unit) {
        return unit.findOwner() == player && this.production.getQueueCapacity(unit) > 0;
    }


    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }

    /**
     * Submits the action's commands: one pause command for each selected producer of the local player.
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if a command was submitted, {@code false} if no selected unit is a producer of the local player
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Player player = issuer.findPlayer();
        boolean submitted = false;

        if (player == null) {
            return false;
        }

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (this.isProducer(player, unit)) {
                issuer.submit(this.commandType, this.commandType.create(this.game, unit, this.paused));

                submitted = true;
            }
        }

        return submitted;
    }
}

package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the request of one command type for the local player ({@link ActionRequest#ofCommand}), so an action checks a command by the rules the
 * game executes it with; a check allocates only when the player changes.
 */
final class CommandRequest {
    private final @NotNull CommandType<?> commandType;

    private @Nullable ActionRequest request;

    /**
     * Creates a {@link CommandRequest} instance.
     *
     * @param commandType the command type the action submits
     */
    CommandRequest(@NotNull CommandType<?> commandType) {
        this.commandType = commandType;

        this.request = null;
    }

    /**
     * Returns the preview of the command type's request for a player: the request a check of the command takes.
     *
     * @param player the player who issues the command
     * @return the preview request
     */
    @NotNull ActionRequest getPreview(@NotNull Player player) {
        ActionRequest held = this.request;

        if (held == null || held.getPlayer() != player) {
            held         = ActionRequest.ofCommand(player, this.commandType);
            this.request = held;
        }

        return held.getPreview();
    }
}

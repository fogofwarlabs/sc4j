package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderValidator;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names who asks for an action and how: the player who issues it, the kind of command that carries it into the simulation, and whether it is only
 * previewed. The player actions take it ({@link PlayerActions}) and the order system hands it to its validator ({@link OrderValidator}), so a
 * game's rules can tell one command from another, a computer player's action from a command, and a preview from an execution.
 * <p>
 * A request without command ({@link #of}) is an action the game takes for the player itself, such as a computer player's; a command type that
 * executes a command names itself ({@link #ofCommand}). A preview ({@link #getPreview()}) is checked by the same rules as the execution and changes
 * nothing: what the client shows on its buttons and what a computer player asks before it acts.
 * <p>
 * A request is immutable and holds its preview, so asking for the preview allocates nothing.
 */
public final class ActionRequest {
    /**
     * Creates an {@link ActionRequest} instance that executes an action a player takes without command.
     *
     * @param player the player who issues the action
     * @return the created {@link ActionRequest} instance
     */
    public static @NotNull ActionRequest of(@NotNull Player player) {
        return new ActionRequest(player, null);
    }

    /**
     * Creates an {@link ActionRequest} instance that executes an action a command of a player carries.
     *
     * @param player  the player who issued the command
     * @param command the type of the command
     * @return the created {@link ActionRequest} instance
     */
    public static @NotNull ActionRequest ofCommand(@NotNull Player player, @NotNull CommandType<?> command) {
        return new ActionRequest(player, command);
    }


    private final @NotNull Player player;
    private final @Nullable CommandType<?> command;

    private final boolean preview;
    private final @NotNull ActionRequest previewRequest;

    /**
     * Creates an {@link ActionRequest} instance that executes, with its preview.
     *
     * @param player  the player who issues the action
     * @param command the type of the command that carries the action, or {@code null} for none
     */
    private ActionRequest(@NotNull Player player, @Nullable CommandType<?> command) {
        this.player  = player;
        this.command = command;

        this.preview        = false;
        this.previewRequest = new ActionRequest(this);
    }

    /**
     * Creates an {@link ActionRequest} instance that previews an executing request.
     *
     * @param execution the executing request
     */
    private ActionRequest(@NotNull ActionRequest execution) {
        this.player  = execution.player;
        this.command = execution.command;

        this.preview        = true;
        this.previewRequest = this;
    }

    /**
     * @return the player who issues the action
     */
    public @NotNull Player getPlayer() {
        return this.player;
    }

    /**
     * @return the type of the command that carries the action, or {@code null} for an action the game takes for the player without command
     */
    public @Nullable CommandType<?> findCommand() {
        return this.command;
    }

    /**
     * @return {@code true} if the action is only checked and changes nothing, {@code false} if it is executed
     */
    public boolean isPreview() {
        return this.preview;
    }

    /**
     * @return the preview of this request: the same player and command, checked only; this request if it is a preview
     */
    public @NotNull ActionRequest getPreview() {
        return this.previewRequest;
    }


    /**
     * @return the player, the command and the mode, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        CommandType<?> type = this.command;
        String commandText = type != null ? "command " + type.getId() : "no command";

        return "(player " + this.player.getIndex() + ", " + commandText + (this.preview ? ", preview)" : ")");
    }
}

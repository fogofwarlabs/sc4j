package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Opens a page of a command display ({@link CommandDisplay#openPage}). The action with {@link CommandPage#ROOT} closes the open page, the
 * action of a back button. It runs at once and submits no command.
 */
public final class OpenPageAction implements CommandAction {
    private final @NotNull CommandDisplay display;
    private final @NotNull CommandPage page;

    /**
     * Creates an {@link OpenPageAction} instance.
     *
     * @param display the command display whose page opens
     * @param page    the page, or {@link CommandPage#ROOT} to close the open page
     */
    public OpenPageAction(@NotNull CommandDisplay display, @NotNull CommandPage page) {
        this.display = display;
        this.page    = page;
    }

    /**
     * @return the command display whose page opens
     */
    public @NotNull CommandDisplay getDisplay() {
        return this.display;
    }

    /**
     * @return the page the action opens, {@link CommandPage#ROOT} for closing the open page
     */
    public @NotNull CommandPage getPage() {
        return this.page;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }


    /**
     * Submits the action's commands. A targeted action stays the pending action of the issuer's
     * {@link org.fogofwarlabs.sc4j.engine.client.command.TargetingMode} while it is issued; if it refuses the target, it keeps waiting for another.
     * <p>
     * Submits no command: opens the action's page on its display.
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} always
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        this.display.openPage(this.page);

        return true;
    }
}

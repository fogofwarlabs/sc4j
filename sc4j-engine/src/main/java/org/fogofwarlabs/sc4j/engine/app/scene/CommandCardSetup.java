package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.command.CancelAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandCardSource;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderTexts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds how a game screen of the engine's scenes commands: the source of the command card's buttons for the selection, the action of a right
 * press on the map, the cancel action of the production queue panel's slots and the texts of the current orders in the selection panel. A look
 * creates it for each game ({@link ClientLook#createCommandCard}).
 */
public final class CommandCardSetup {
    private final @NotNull CommandCardSource source;

    private final @Nullable CommandAction defaultAction;
    private final @Nullable CancelAction cancelAction;

    private final @Nullable OrderTexts orderTexts;

    /**
     * Creates a {@link CommandCardSetup} instance.
     *
     * @param source        the source of the command card's buttons
     * @param defaultAction the action of a right press on the map, or {@code null} for none
     * @param cancelAction  the action the production queue panel's slots cancel with, or {@code null} for none
     * @param orderTexts    the texts of the current orders in the selection panel, or {@code null} for none
     */
    public CommandCardSetup(@NotNull CommandCardSource source,
                            @Nullable CommandAction defaultAction, @Nullable CancelAction cancelAction,
                            @Nullable OrderTexts orderTexts) {
        this.source = source;

        this.defaultAction = defaultAction;
        this.cancelAction  = cancelAction;

        this.orderTexts = orderTexts;
    }

    /**
     * @return the source of the command card's buttons for the selection
     */
    public @NotNull CommandCardSource getSource() {
        return this.source;
    }

    /**
     * @return the action of a right press on the map, or {@code null} for none
     */
    public @Nullable CommandAction findDefaultAction() {
        return this.defaultAction;
    }

    /**
     * @return the action the production queue panel's slots cancel with, or {@code null} for none
     */
    public @Nullable CancelAction findCancelAction() {
        return this.cancelAction;
    }

    /**
     * @return the texts of the current orders in the selection panel, or {@code null} for none
     */
    public @Nullable OrderTexts findOrderTexts() {
        return this.orderTexts;
    }
}

package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the buttons of the {@link CommandCard} for the local player's selection and the card's open {@link CommandPage}. A source that knows
 * no pages implements the method without the page.
 */
@FunctionalInterface
public interface CommandCardSource {
    /**
     * Creates the buttons for a selection.
     *
     * @param player    the local player
     * @param selection the selected units in selection order, not empty
     * @param capacity  the number of cells of the command card, the maximum button count
     * @return the buttons; a button without a cell takes the next free cell row by row
     */
    @NotNull List<@NotNull CommandButton> createButtons(@NotNull Player player, @NotNull List<@NotNull Unit> selection, int capacity);

    /**
     * Creates the buttons for a selection and the card's open page. The default creates the buttons for the selection alone
     * ({@link #createButtons(Player, List, int)}).
     *
     * @param player    the local player
     * @param selection the selected units in selection order, not empty
     * @param capacity  the number of cells of the command card, the maximum button count
     * @param page      the card's open page, {@link CommandPage#ROOT} while no other page is open
     * @return the buttons; a button without a cell takes the next free cell row by row
     */
    default @NotNull List<@NotNull CommandButton> createButtons(@NotNull Player player, @NotNull List<@NotNull Unit> selection, int capacity,
                                                                @NotNull CommandPage page) {
        return this.createButtons(player, selection, capacity);
    }
}

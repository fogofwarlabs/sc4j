package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the buttons of the {@link CommandCard} for the local player's selection.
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
}

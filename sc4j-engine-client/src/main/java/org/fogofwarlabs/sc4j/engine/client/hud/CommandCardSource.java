package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the buttons of the {@link CommandCard} for the local player's selection; the game screen asks again at every update and shows the
 * buttons when they changed.
 */
@FunctionalInterface
public interface CommandCardSource {
    /**
     * Creates the buttons for a selection.
     *
     * @param player    the local player
     * @param selection the selected units in selection order, not empty
     * @param capacity  the number of cells of the command card, which the buttons must not exceed
     * @return the buttons; a button that names its cell shows there, the others take the free cells row by row
     */
    @NotNull List<@NotNull CommandButton> createButtons(@NotNull Player player, @NotNull List<@NotNull Unit> selection, int capacity);
}

package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the selection panel role of a HUD: shows the selected units, with the texts of their current orders, and while nothing is selected the
 * forces of a player. The engine default is the {@link SelectionPanel}.
 */
public interface SelectionDisplay extends HudPart {
    /**
     * @return the texts of the current orders, or {@code null} if the display shows no order text of the engine
     */
    @Nullable OrderTexts findOrderTexts();

    /**
     * Sets the texts of the current orders of the selected units; a display with texts of its own may ignore them.
     *
     * @param orderTexts the order texts, or {@code null} to show none
     */
    void setOrderTexts(@Nullable OrderTexts orderTexts);

    /**
     * @return the player whose forces the display shows while nothing is selected, or {@code null} for the local player
     */
    @Nullable Player findOverviewPlayer();

    /**
     * Sets the player whose forces the display shows while nothing is selected, for example the viewed player of a replay.
     *
     * @param player the player, or {@code null} for the local player
     */
    void setOverviewPlayer(@Nullable Player player);
}

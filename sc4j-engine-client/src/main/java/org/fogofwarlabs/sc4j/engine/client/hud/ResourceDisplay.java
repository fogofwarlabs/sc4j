package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the resource display role of a HUD: shows a player's resources and capacities, the local player's, or while the session has none (a
 * replay or an observer) the player the screen views. The engine default is the {@link ResourceBar}.
 */
public interface ResourceDisplay extends HudPart {
    /**
     * @return the player whose resources a session without local player shows, or {@code null} for none
     */
    @Nullable Player getViewedPlayer();

    /**
     * Sets the player whose resources a session without local player shows, for example the player a replay's viewer follows.
     *
     * @param player the player, or {@code null} to show none
     * @param name   the player's shown name
     */
    void setViewedPlayer(@Nullable Player player, @NotNull String name);
}

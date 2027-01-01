package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fills the resource display role of a HUD: shows the resources and capacities of the local player or, in a session without one, of the viewed
 * player. The engine default is the {@link ResourceBar}.
 */
public interface ResourceDisplay extends HudPart {
    /**
     * @return the player whose resources a session without local player shows, or {@code null} for none
     */
    @Nullable Player findViewedPlayer();

    /**
     * Sets the player whose resources a session without local player shows, for example the player a replay's viewer follows.
     *
     * @param player the player, or {@code null} to show none
     * @param name   the player's shown name
     */
    void setViewedPlayer(@Nullable Player player, @NotNull String name);
}

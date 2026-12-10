package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.TargetPicker;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Fills the minimap role of a HUD: shows the whole map, moves the camera and, as a {@link TargetPicker}, gives the map position under a point of
 * its widget. It marks world positions for a while with pings of a {@link MinimapPingKind} or in a player's colour. The engine default is the
 * {@link Minimap}.
 */
public interface MinimapDisplay extends HudPart, TargetPicker {
    /**
     * @return the width-to-height ratio of the map as the minimap shows it, positive
     */
    float getMapAspect();


    /**
     * Lets time pass for what the minimap animates, for example its pings.
     *
     * @param milliseconds the time since the last frame
     */
    void update(long milliseconds);

    /**
     * Marks a world position for a while with a ping of a kind, for example where a unit of the local player is attacked.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @param kind   the kind of the ping, for example {@link MinimapPingKind#ALERT}
     */
    void addPing(int worldX, int worldY, @NotNull MinimapPingKind kind);

    /**
     * Marks a world position for a while with a ping in a player's colour, for example where an ally points.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @param player the player whose colour the ping shows
     */
    void addPing(int worldX, int worldY, @NotNull Player player);
}

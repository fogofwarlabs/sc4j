package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.jetbrains.annotations.NotNull;

/**
 * Fills the replay controls role of a HUD: shows the playback of a replay and controls its player (pause, speed, seeking, the followed player).
 * The HUD hosts it in its queue region in place of the production queue. The engine default is the {@link ReplayPanel}.
 */
public interface ReplayControls extends HudPart {
    /**
     * @return the replay player the controls show and control
     */
    @NotNull ReplayPlayer getPlayer();
}

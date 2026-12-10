package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Fills a role of a {@link HudLayer}; every HUD role extends it. The layer draws and routes the part's widget and its {@link HudLayout} places
 * it. A part the game's own renderer draws holds a {@link HudArea}.
 */
public interface HudPart {
    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @NotNull Widget getWidget();


    /**
     * Disposes resources.
     * <p>
     * The HUD closes a part it replaces and every part it holds when it closes; the default holds none.
     */
    default void close() {
    }
}

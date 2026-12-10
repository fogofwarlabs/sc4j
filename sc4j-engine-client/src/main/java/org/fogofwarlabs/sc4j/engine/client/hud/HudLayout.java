package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Places the parts of a {@link HudLayer} on the screen: the bounds of each part's widget, the command display's grid and the screen edges the
 * HUD covers ({@link HudLayer#setViewInsets}). The engine default is {@link StandardHudLayout}; a game sets its own with
 * {@link HudLayer#setHudLayout}.
 */
public interface HudLayout {
    /**
     * @return the number of button columns of the command display, positive
     */
    int getCommandColumns();

    /**
     * @return the number of button rows of the command display, positive
     */
    int getCommandRows();


    /**
     * Lays the HUD out on a screen.
     *
     * @param hud    the HUD layer, already as large as the screen
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    void layOut(@NotNull HudLayer hud, float width, float height);
}

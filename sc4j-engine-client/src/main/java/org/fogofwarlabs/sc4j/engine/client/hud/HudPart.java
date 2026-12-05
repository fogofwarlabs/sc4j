package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Fills a role of a game screen's HUD: the contract every HUD role extends ({@link ResourceDisplay}, {@link MinimapDisplay},
 * {@link SelectionDisplay}, {@link CommandDisplay}, {@link QueueDisplay}, {@link ReplayControls}, {@link MessageDisplay}; the console plate is a
 * plain part). A {@link HudLayer} holds one part per role and draws and routes the part's widget; its {@link HudLayout} places the widget. The
 * engine widgets are the default parts and are their own widgets; a game fills a role with a widget of its own, or with an object that shows
 * itself through a widget it holds. A part that the game's own renderer draws holds a {@link HudArea}: the HUD places, finds and routes it like
 * the other widgets and draws nothing there, and runs the left presses on it through the area's {@link HudPressHandler}, if it has one.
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

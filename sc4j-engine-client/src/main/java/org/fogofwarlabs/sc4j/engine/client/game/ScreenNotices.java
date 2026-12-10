package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.production.ProductionWaitListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Tells a game screen's {@link HudListener} of HUD presses, refused actions, selections and production waits.
 * <p>
 * The screen frames each input event with {@link #beginEvent} and {@link #endEvent} and calls {@link #update} at every frame. The engine
 * default is {@link StandardScreenNotices}.
 */
public interface ScreenNotices extends ProductionWaitListener.Handler {
    /**
     * @return the listener of the HUD's button presses and refused actions, or {@code null} for none
     */
    @Nullable HudListener getListener();

    /**
     * Sets the listener of the HUD's button presses and refused actions.
     *
     * @param listener the listener, or {@code null} for none
     */
    void setListener(@Nullable HudListener listener);


    /**
     * Begins an input event.
     */
    void beginEvent();

    /**
     * Notes that the current input event pressed a HUD button.
     */
    void notePress();

    /**
     * Ends an input event and tells the listener of its HUD button press unless an action was refused in the event.
     */
    void endEvent();

    /**
     * Tells the listener of a HUD button press at once unless an action was refused in the current event.
     */
    void reportPress();

    /**
     * Tells the listener of a refused action with the refusal as a message line.
     *
     * @param refusal the refused verdict
     */
    void reportRefusal(@NotNull ActionVerdict refusal);

    /**
     * Tells the listener that the player's input selected units.
     *
     * @param units the selected units in selection order
     */
    void reportSelection(@NotNull List<@NotNull Unit> units);

    /**
     * Tells the listener of the production waits since the last update.
     */
    void update();
}

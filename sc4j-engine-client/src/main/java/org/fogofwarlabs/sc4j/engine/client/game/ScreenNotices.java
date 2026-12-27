package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Tells a game screen's {@link HudListener}s of HUD presses, refused actions and selections.
 * <p>
 * The screen frames each input event with {@link #beginEvent} and {@link #endEvent} and calls {@link #update} at every frame. The engine
 * default is {@link StandardScreenNotices}.
 */
public interface ScreenNotices {
    /**
     * Adds a listener of the HUD's button presses, selections and refused actions, called after the listeners added before it.
     *
     * @param listener the listener
     */
    void addListener(@NotNull HudListener listener);

    /**
     * Removes a listener of the HUD's button presses, selections and refused actions.
     *
     * @param listener the listener
     * @return {@code true} if the notices held the listener, {@code false} otherwise
     */
    boolean removeListener(@NotNull HudListener listener);


    /**
     * Begins an input event.
     */
    void beginEvent();

    /**
     * Notes that the current input event pressed a HUD button.
     */
    void notePress();

    /**
     * Ends an input event and tells the listeners of its HUD button press unless an action was refused in the event.
     */
    void endEvent();

    /**
     * Tells the listeners of a HUD button press at once unless an action was refused in the current event.
     */
    void reportPress();

    /**
     * Tells the listeners of a refused action with the refusal as a message line.
     *
     * @param refusal the refused verdict
     */
    void reportRefusal(@NotNull ActionVerdict refusal);

    /**
     * Tells the listeners that the player's input selected units.
     *
     * @param units the selected units in selection order
     */
    void reportSelection(@NotNull List<@NotNull Unit> units);

    /**
     * Updates the notices at every frame, after the screen played the effects of the frame ({@link GameScreen#playEffects}).
     */
    void update();
}

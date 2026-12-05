package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.production.ProductionWaitListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Tells a game screen's {@link HudListener} what the player does and what holds the player back: the notices part of the screen. The screen
 * frames each input event ({@link #beginEvent}, {@link #endEvent}), notes the HUD presses of its route, reports presses outside it, the issuer's
 * refusals and the selections the player's input made, hands it the simulation's production waits (as a {@link ProductionWaitListener.Handler})
 * and updates it at every frame. The engine default is the {@link StandardScreenNotices} (message lines in the engine texts of the run's
 * locale); a game with messages and rules of its own supplies its own notices.
 */
public interface ScreenNotices extends ProductionWaitListener.Handler {
    /**
     * @return the listener of the HUD's button presses and refused actions, or {@code null} for none
     */
    @Nullable HudListener getListener();

    /**
     * Sets the listener of the HUD's button presses and refused actions, for example the game's sounds and messages.
     *
     * @param listener the listener, or {@code null} for none
     */
    void setListener(@Nullable HudListener listener);


    /**
     * Begins an input event: the event's HUD button press ({@link #notePress}) is told at its end ({@link #endEvent}) unless a refusal is reported
     * meanwhile.
     */
    void beginEvent();

    /**
     * Notes that the current input event pressed a HUD button, told at the event's end.
     */
    void notePress();

    /**
     * Ends an input event: tells the listener of the event's HUD button press, unless the button's action was refused.
     */
    void endEvent();

    /**
     * Tells the listener that a press on a HUD button ran it, unless an action was refused in the current event; a press outside the screen's
     * input route (for example on the waiting dialog) is told at once.
     */
    void reportPress();

    /**
     * Tells the listener of an action the game's rules refused, with the refusal as a message line.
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
     * Tells the listener of what the production waits since the last update hold back, for example the first producer of the local player that
     * started waiting.
     */
    void update();
}

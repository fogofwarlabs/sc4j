package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.client.hud.HudText;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionWaitListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Tells a game screen's {@link HudListener} what the player does and what holds the player back, the engine default {@link ScreenNotices}: a press
 * that runs a HUD button (unless its action was refused in the same input event), units the player's input selected, a refused action with its
 * message line, and a producer of the local player whose front entry started waiting, heard from the simulation's production wait effects
 * ({@link ProductionWaitListener}), at most one per update. Message lines are the engine texts of the run's locale ({@link HudTexts#describe},
 * {@link HudText#MESSAGE}).
 */
public final class StandardScreenNotices implements ScreenNotices {
    private final @NotNull GameView view;
    private final @NotNull HudTexts texts;
    private final @NotNull ContentNames names;

    private @Nullable HudListener listener;

    private boolean pressedInEvent;
    private boolean refusedInEvent;

    private @Nullable Unit waitingProducer;
    private @NotNull ActionVerdict waitingVerdict;

    /**
     * Creates a {@link StandardScreenNotices} instance without listener.
     *
     * @param view  the game view
     * @param texts the engine texts of the run's locale, the texts of the messages
     * @param names the shown names of the content
     */
    public StandardScreenNotices(@NotNull GameView view, @NotNull HudTexts texts, @NotNull ContentNames names) {
        this.view  = view;
        this.texts = texts;
        this.names = names;

        this.listener = null;

        this.pressedInEvent = false;
        this.refusedInEvent = false;

        this.waitingProducer = null;
        this.waitingVerdict  = ActionVerdict.ALLOWED;
    }

    /**
     * @return the listener of the HUD's button presses and refused actions, or {@code null} for none
     */
    @Override
    public @Nullable HudListener getListener() {
        return this.listener;
    }

    /**
     * Sets the listener of the HUD's button presses and refused actions, for example the game's sounds and messages.
     *
     * @param listener the listener, or {@code null} for none
     */
    @Override
    public void setListener(@Nullable HudListener listener) {
        this.listener = listener;
    }


    /**
     * Begins an input event: the event's HUD button press ({@link #notePress}) is told at its end ({@link #endEvent}) unless a refusal is reported
     * meanwhile.
     */
    @Override
    public void beginEvent() {
        this.pressedInEvent = false;
        this.refusedInEvent = false;
    }

    /**
     * Notes that the current input event pressed a HUD button, told at the event's end.
     */
    @Override
    public void notePress() {
        this.pressedInEvent = true;
    }

    /**
     * Ends an input event: tells the listener of the event's HUD button press, unless the button's action was refused.
     */
    @Override
    public void endEvent() {
        if (this.pressedInEvent) {
            this.reportPress();
        }

        this.pressedInEvent = false;
    }

    /**
     * Tells the listener that a press on a HUD button ran it, unless an action was refused in the current event; a press outside the screen's
     * input route (for example on the waiting dialog) is told at once.
     */
    @Override
    public void reportPress() {
        HudListener current = this.listener;

        if (current != null && !this.refusedInEvent) {
            current.onButtonPressed();
        }
    }

    /**
     * Tells the listener of an action the game's rules refused, with the refusal as a message line.
     *
     * @param refusal the refused verdict
     */
    @Override
    public void reportRefusal(@NotNull ActionVerdict refusal) {
        HudListener current = this.listener;

        this.refusedInEvent = true;

        if (current != null) {
            current.onCommandRefused(refusal, this.describe(refusal));
        }
    }

    /**
     * Tells the listener that the player's input selected units.
     *
     * @param units the selected units in selection order
     */
    @Override
    public void reportSelection(@NotNull List<@NotNull Unit> units) {
        HudListener current = this.listener;

        if (current != null) {
            current.onUnitsSelected(units);
        }
    }

    /**
     * Called once for each producer whose front entry started to wait, when the journal plays the effect at its play step, while the
     * producer is still the unit that started to wait.
     * <p>
     * Keeps the first producer of the local player that started waiting since the last update; the others count as told.
     *
     * @param producer the producer
     * @param verdict  the verdict the entry waits on, such as the capacity its owner lacks
     */
    @Override
    public void onWaitStarted(@NotNull Unit producer, @NotNull ActionVerdict verdict) {
        Player player = this.view.getLocalPlayer();

        if (player == null || this.waitingProducer != null || this.view.getUnitView(producer).getOwner() != player) {
            return;
        }

        this.waitingProducer = producer;
        this.waitingVerdict  = verdict;
    }

    /**
     * Tells the listener of the producer of the local player that started waiting first since the last update.
     */
    @Override
    public void update() {
        Unit started = this.waitingProducer;
        ActionVerdict startedVerdict = this.waitingVerdict;
        HudListener current = this.listener;

        this.waitingProducer = null;
        this.waitingVerdict  = ActionVerdict.ALLOWED;

        if (started != null && current != null) {
            current.onProductionWaiting(started, startedVerdict, this.describe(startedVerdict));
        }
    }

    private @NotNull String describe(@NotNull ActionVerdict verdict) {
        return this.texts.format(HudText.MESSAGE, this.texts.describe(verdict, this.names));
    }
}

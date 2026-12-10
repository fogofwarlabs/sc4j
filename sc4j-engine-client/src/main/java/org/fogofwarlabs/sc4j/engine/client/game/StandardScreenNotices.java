package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.client.hud.HudText;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Tells a game screen's {@link HudListener} of HUD presses, refused actions, selections and production waits, the engine default
 * {@link ScreenNotices}.
 * <p>
 * Each update tells at most one producer of the local player that started waiting. Message lines come from {@link HudTexts}.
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
     * @param texts the engine texts of the messages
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
     * Sets the listener of the HUD's button presses and refused actions.
     *
     * @param listener the listener, or {@code null} for none
     */
    @Override
    public void setListener(@Nullable HudListener listener) {
        this.listener = listener;
    }


    /**
     * Begins an input event.
     */
    @Override
    public void beginEvent() {
        this.pressedInEvent = false;
        this.refusedInEvent = false;
    }

    /**
     * Notes that the current input event pressed a HUD button.
     */
    @Override
    public void notePress() {
        this.pressedInEvent = true;
    }

    /**
     * Ends an input event and tells the listener of its HUD button press unless an action was refused in the event.
     */
    @Override
    public void endEvent() {
        if (this.pressedInEvent) {
            this.reportPress();
        }

        this.pressedInEvent = false;
    }

    /**
     * Tells the listener of a HUD button press at once unless an action was refused in the current event.
     */
    @Override
    public void reportPress() {
        HudListener current = this.listener;

        if (current != null && !this.refusedInEvent) {
            current.onButtonPressed();
        }
    }

    /**
     * Tells the listener of a refused action with the refusal as a message line.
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
     * Called once for each producer whose front entry started to wait, at the journal's play step, while the producer is still alive in
     * its slot.
     * <p>
     * Keeps the first producer of the local player that started waiting since the last update and ignores the others.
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
     * Tells the listener of the production waits since the last update.
     * <p>
     * Tells the first producer of the local player that started waiting since the last update.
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

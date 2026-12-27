package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.client.console.Console;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.HudText;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapPingKind;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.combat.UnitDamagedEvent;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.event.*;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitCompletedEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitTypeChangedEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionWaitStartedEvent;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerMessageSentEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Tells a player of a game screen what happens to its units and what the triggers tell it, from the predicted post-events of the screen's session
 * ({@link PresentationEventBus}, {@link Delivery#PREDICTED}):
 * <ul>
 *     <li>a spawned unit that completes ({@link UnitCompletedEvent}) or a complete unit that changes its type ({@link UnitTypeChangedEvent}) is
 *     ready ({@link AppText#NOTICE_READY}, {@link ClientSound#UNIT_READY});</li>
 *     <li>a building whose construction completes ({@link UnitCompletedEvent}) is built ({@link AppText#NOTICE_BUILT},
 *     {@link ClientSound#CONSTRUCTION_DONE});</li>
 *     <li>a complete unit that takes damage ({@link UnitDamagedEvent}), also damage that its damage layers absorb, from anything but the player
 *     itself is under attack ({@link AppText#NOTICE_UNDER_ATTACK}, {@link ClientSound#UNDER_ATTACK}), at most once per
 *     {@value #ATTACK_INTERVAL_MILLISECONDS} milliseconds of game time, which also pings the minimap where the unit stands
 *     ({@link MinimapPingKind#ALERT});</li>
 *     <li>a producer of the player whose front queue entry starts to wait ({@link ProductionWaitStartedEvent}) shows the wait as a HUD message
 *     line ({@link HudText#MESSAGE}, {@link HudTexts#describe}) with {@link ClientSound#REFUSAL}, at most once per frame ({@link #update});</li>
 *     <li>a message a trigger sends to the player ({@link TriggerMessageSentEvent}) shows its text as it is, without a sound.</li>
 * </ul>
 * Each notification of a unit plays the look's sound ({@link ClientLook#play}); every message shows in a console, a unit's message with the unit
 * type's shown name. Subscribe the notifications to the presentation bus attached to the simulation of the screen's session ({@link #subscribe}),
 * update them at the end of every frame ({@link #update}) and close them with the screen ({@link #close}).
 * <p>
 * The bus delivers an event once across the ticks that run again. A retracted notification ({@link PresentationListener#onRetracted}) stops its
 * sound if at least {@link SoundEffectListener#DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS} of it is left; its message and its ping stay. A retracted
 * attack no longer counts for the interval, nor do the attacks before a resync ({@link PresentationListener#onResync}); a retracted wait no
 * longer counts for its frame.
 */
public class StandardNotifications {
    /**
     * The game time between two under-attack notifications in milliseconds.
     */
    public static final int ATTACK_INTERVAL_MILLISECONDS = 10_000;

    private static final long MICROSECONDS_PER_MILLISECOND = 1000;
    /**
     * The notifications whose sounds a retraction can still stop.
     */
    private static final int RECENT_COUNT = 16;

    /**
     * Notifies ready and built units.
     */
    private final class CompletionListener implements PresentationListener<UnitCompletedEvent> {
        /**
         * Called when the bus delivers an event of the subscribed type.
         * <p>
         * Notifies a unit of the player: built if it was under construction, ready otherwise.
         *
         * @param event the event, read-only
         */
        @Override
        public void onEvent(@NotNull UnitCompletedEvent event) {
            StandardNotifications notifications = StandardNotifications.this;
            Unit unit = event.getUnit();

            notifications.forget(event);

            if (unit.getOwner() != notifications.player) {
                return;
            }

            if (event.getPreviousState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
                notifications.notify(event, unit, ClientSound.CONSTRUCTION_DONE, AppText.NOTICE_BUILT);
            } else {
                notifications.notify(event, unit, ClientSound.UNIT_READY, AppText.NOTICE_READY);
            }
        }

        /**
         * Called when a rollback took back a delivered event or changed its content.
         * <p>
         * Stops the sound of the event's notification.
         *
         * @param event the event as it was delivered, read-only
         */
        @Override
        public void onRetracted(@NotNull UnitCompletedEvent event) {
            StandardNotifications.this.retract(event);
        }
    }

    /**
     * Notifies units that change their type.
     */
    private final class TypeChangeListener implements PresentationListener<UnitTypeChangedEvent> {
        /**
         * Called when the bus delivers an event of the subscribed type.
         * <p>
         * Notifies a complete unit of the player as ready.
         *
         * @param event the event, read-only
         */
        @Override
        public void onEvent(@NotNull UnitTypeChangedEvent event) {
            StandardNotifications notifications = StandardNotifications.this;
            Unit unit = event.getUnit();

            notifications.forget(event);

            if (unit.getOwner() == notifications.player && unit.isComplete()) {
                notifications.notify(event, unit, ClientSound.UNIT_READY, AppText.NOTICE_READY);
            }
        }

        /**
         * Called when a rollback took back a delivered event or changed its content.
         * <p>
         * Stops the sound of the event's notification.
         *
         * @param event the event as it was delivered, read-only
         */
        @Override
        public void onRetracted(@NotNull UnitTypeChangedEvent event) {
            StandardNotifications.this.retract(event);
        }
    }

    /**
     * Notifies attacks on the player's units.
     */
    private final class DamageListener implements PresentationListener<UnitDamagedEvent> {
        /**
         * Called when the bus delivers an event of the subscribed type.
         * <p>
         * Notifies the attack on a complete unit of the player once the interval since the last notified attack passed, and pings the minimap.
         *
         * @param event the event, read-only
         */
        @Override
        public void onEvent(@NotNull UnitDamagedEvent event) {
            StandardNotifications notifications = StandardNotifications.this;

            notifications.forget(event);
            notifications.notifyAttack(event);
        }

        /**
         * Called when a rollback took back a delivered event or changed its content.
         * <p>
         * Stops the sound of the event's notification; a notified attack no longer counts for the interval.
         *
         * @param event the event as it was delivered, read-only
         */
        @Override
        public void onRetracted(@NotNull UnitDamagedEvent event) {
            StandardNotifications notifications = StandardNotifications.this;

            if (notifications.attackEvent == event) {
                notifications.attackEvent = null;
                notifications.attacked    = notifications.previousAttacked;
                notifications.attackTick  = notifications.previousAttackTick;
            }

            notifications.retract(event);
        }

        /**
         * Called after the shown course jumped.
         * <p>
         * Forgets the attacks notified before.
         */
        @Override
        public void onResync() {
            StandardNotifications notifications = StandardNotifications.this;

            notifications.attackEvent = null;
            notifications.attacked    = false;
        }
    }

    /**
     * Notifies producers of the player that start to wait.
     */
    private final class WaitListener implements PresentationListener<ProductionWaitStartedEvent> {
        /**
         * Called when the bus delivers an event of the subscribed type.
         * <p>
         * Notifies the wait of a producer of the player that is in the game, unless a wait was notified in the same frame.
         *
         * @param event the event, read-only
         */
        @Override
        public void onEvent(@NotNull ProductionWaitStartedEvent event) {
            StandardNotifications notifications = StandardNotifications.this;

            notifications.forget(event);
            notifications.notifyWait(event);
        }

        /**
         * Called when a rollback took back a delivered event or changed its content.
         * <p>
         * Stops the sound of the event's notification; a notified wait no longer counts for its frame.
         *
         * @param event the event as it was delivered, read-only
         */
        @Override
        public void onRetracted(@NotNull ProductionWaitStartedEvent event) {
            StandardNotifications notifications = StandardNotifications.this;

            if (notifications.waitEvent == event) {
                notifications.waitEvent = null;
                notifications.waited    = false;
            }

            notifications.retract(event);
        }

        /**
         * Called after the shown course jumped.
         * <p>
         * Forgets the wait notified before.
         */
        @Override
        public void onResync() {
            StandardNotifications notifications = StandardNotifications.this;

            notifications.waitEvent = null;
            notifications.waited    = false;
        }
    }

    /**
     * Shows the messages of triggers to the player.
     */
    private final class TriggerMessageListener implements PresentationListener<TriggerMessageSentEvent> {
        /**
         * Called when the bus delivers an event of the subscribed type.
         * <p>
         * Shows the text of a message to the player.
         *
         * @param event the event, read-only
         */
        @Override
        public void onEvent(@NotNull TriggerMessageSentEvent event) {
            StandardNotifications notifications = StandardNotifications.this;

            if (event.getPlayer() == notifications.player) {
                notifications.console.addLine(event.getText());
            }
        }
    }


    private final @NotNull StandardClient standard;
    private final @NotNull GameScreen screen;
    private final @NotNull Console console;

    private final @NotNull Player player;
    private final @NotNull Game game;
    private final int attackIntervalTicks;

    private final @NotNull List<@NotNull Subscription> subscriptions;

    private final @Nullable PostEvent @NotNull [] recentEvents;
    private final @Nullable SoundPlayback @NotNull [] recentPlaybacks;
    private int recentNext;

    private @Nullable UnitDamagedEvent attackEvent;
    private boolean attacked;
    private int attackTick;
    private boolean previousAttacked;
    private int previousAttackTick;

    private @Nullable ProductionWaitStartedEvent waitEvent;
    private boolean waited;

    /**
     * Creates a {@link StandardNotifications} instance of a player of a screen's game; it notifies once it is subscribed ({@link #subscribe}).
     *
     * @param standard the shared services of the default scenes, with the look that plays the sounds and the names of the content
     * @param screen   the screen whose view and minimap the notifications use
     * @param console  the console that shows the messages
     * @param player   the player the notifications are for
     */
    public StandardNotifications(@NotNull StandardClient standard, @NotNull GameScreen screen, @NotNull Console console, @NotNull Player player) {
        Game shown = screen.getSession().getGame();

        this.standard = standard;
        this.screen   = screen;
        this.console  = console;

        this.player              = player;
        this.game                = shown;
        this.attackIntervalTicks = (int) shown.getDefinition().getTickRate().toTicks(ATTACK_INTERVAL_MILLISECONDS * MICROSECONDS_PER_MILLISECOND);

        this.subscriptions = new ArrayList<>();

        this.recentEvents    = new PostEvent[RECENT_COUNT];
        this.recentPlaybacks = new SoundPlayback[RECENT_COUNT];
        this.recentNext      = 0;

        this.attackEvent        = null;
        this.attacked           = false;
        this.attackTick         = 0;
        this.previousAttacked   = false;
        this.previousAttackTick = 0;

        this.waitEvent = null;
        this.waited    = false;
    }


    /**
     * Subscribes the notifications to a presentation bus, the one attached to the simulation of the screen's session.
     *
     * @param events the presentation bus
     */
    public void subscribe(@NotNull PresentationEventBus events) {
        List<Subscription> added = this.subscriptions;

        added.add(events.addListener(UnitCompletedEvent.TYPE, new CompletionListener(), Delivery.PREDICTED));
        added.add(events.addListener(UnitTypeChangedEvent.TYPE, new TypeChangeListener(), Delivery.PREDICTED));
        added.add(events.addListener(UnitDamagedEvent.TYPE, new DamageListener(), Delivery.PREDICTED));
        added.add(events.addListener(ProductionWaitStartedEvent.TYPE, new WaitListener(), Delivery.PREDICTED));
        added.add(events.addListener(TriggerMessageSentEvent.TYPE, new TriggerMessageListener(), Delivery.PREDICTED));
    }

    /**
     * Ends a frame: a producer that starts to wait in the next frame is notified again.
     */
    public void update() {
        this.waitEvent = null;
        this.waited    = false;
    }

    /**
     * Closes the subscriptions of the notifications ({@link #subscribe}).
     */
    public void close() {
        List<Subscription> added = this.subscriptions;

        for (int index = 0; index < added.size(); index++) {
            added.get(index).close();
        }

        added.clear();
    }

    private void notifyAttack(@NotNull UnitDamagedEvent event) {
        Unit unit = event.getTargetUnit();
        int tick = this.game.getClock().getTick();

        if (unit.getOwner() != this.player || !unit.isComplete() || event.getCredit().getAttackerPlayer() == this.player) {
            return;
        }

        if (this.attacked && tick - this.attackTick < this.attackIntervalTicks) {
            return;
        }

        UnitView unitView = this.screen.getView().getUnitView(unit);
        MinimapDisplay minimap = this.screen.getHud().getMinimapDisplay();

        this.previousAttacked   = this.attacked;
        this.previousAttackTick = this.attackTick;
        this.attackEvent        = event;
        this.attacked           = true;
        this.attackTick         = tick;

        if (minimap != null) {
            minimap.addPing(unitView.getX(), unitView.getY(), MinimapPingKind.ALERT);
        }

        this.show(event, ClientSound.UNDER_ATTACK, this.standard.getTexts().get(AppText.NOTICE_UNDER_ATTACK));
    }

    /**
     * Notifies the wait of a producer of the player that is in the game, at most once per frame.
     */
    private void notifyWait(@NotNull ProductionWaitStartedEvent event) {
        Unit producer = event.getProducer();
        HudTexts texts = this.screen.getTexts();

        if (producer.getOwner() != this.player || !producer.isInGame() || this.waited) {
            return;
        }

        this.waitEvent = event;
        this.waited    = true;

        this.show(event, ClientSound.REFUSAL, texts.format(HudText.MESSAGE, texts.describe(event.getVerdict(), this.screen.getNames())));
    }

    private void notify(@NotNull PostEvent event, @NotNull Unit unit, @NotNull ClientSound sound, @NotNull AppText text) {
        UnitType type = unit.getType();

        if (type != null) {
            this.show(event, sound, this.standard.getTexts().format(text, this.standard.getLook().getNames().getName(type)));
        }
    }

    /**
     * Drops what the notifications keep of an event object that the bus delivers again for a later event: its playback, its notified attack
     * and its notified wait.
     */
    private void forget(@NotNull PostEvent event) {
        if (this.attackEvent == event) {
            this.attackEvent = null;
        }

        if (this.waitEvent == event) {
            this.waitEvent = null;
        }

        for (int slot = 0; slot < RECENT_COUNT; slot++) {
            if (this.recentEvents[slot] == event) {
                this.recentEvents[slot]    = null;
                this.recentPlaybacks[slot] = null;
            }
        }
    }

    /**
     * Plays the sound and shows the message of a notification, and keeps its playback for a retraction of the event.
     */
    private void show(@NotNull PostEvent event, @NotNull ClientSound sound, @NotNull String message) {
        int slot = this.recentNext;

        this.recentEvents[slot]    = event;
        this.recentPlaybacks[slot] = this.standard.getLook().play(sound);

        this.recentNext = (slot + 1) % RECENT_COUNT;

        this.console.addLine(message);
    }

    /**
     * Stops the sound of the notification of a retracted event if at least {@link SoundEffectListener#DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS}
     * of it is left.
     */
    private void retract(@NotNull PostEvent event) {
        for (int slot = 0; slot < RECENT_COUNT; slot++) {
            if (this.recentEvents[slot] != event) {
                continue;
            }

            SoundPlayback playback = this.recentPlaybacks[slot];

            this.recentEvents[slot]    = null;
            this.recentPlaybacks[slot] = null;

            if (playback != null && playback.getRemainingNanos() >= SoundEffectListener.DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS) {
                playback.stop();
            }

            return;
        }
    }
}

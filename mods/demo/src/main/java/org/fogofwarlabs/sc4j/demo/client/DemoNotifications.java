package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.client.audio.PlayingSound;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapPingKind;
import org.fogofwarlabs.sc4j.engine.client.view.CombatView;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffect;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Tells the person what happens to their units, from the game view after each tick: a unit that appears complete is ready, a building
 * whose construction completes is done, and a unit that loses hit points is under attack (at most once per {@value #ATTACK_INTERVAL} game
 * ticks), which also pings the minimap where the unit stands. Each notification plays its pack sound and shows a message.
 * <p>
 * The notifications are effects of their tick ({@link TickEffects}), keyed by the tick, the unit and the kind: a tick that a rollback
 * session runs again notifies nothing twice. After a restore the notifications take in the restored units without notifying. A rollback that
 * removes a notification from its tick stops its sound if at least {@link #MINIMUM_STOPPED_REMAINDER_NANOS} of it is left, as the engine's sound
 * listener does; its message and its ping stay.
 */
public final class DemoNotifications implements TickListener {
    /**
     * The ticks between two under-attack notifications.
     */
    public static final int ATTACK_INTERVAL = 240;

    /**
     * The colour of the minimap ping of an attack, packed {@code 0xRRGGBBAA}.
     */
    public static final int ATTACK_PING_COLOR = 0xFF3020FF;
    /**
     * The kind of the minimap ping of an attack, drawn in {@link #ATTACK_PING_COLOR}.
     */
    public static final @NotNull MinimapPingKind ATTACK_PING = MinimapPingKind.of("attack", ATTACK_PING_COLOR);

    /**
     * The least time in nanoseconds the sound of a cancelled notification must still play to be stopped: the engine sound listener's default.
     */
    public static final long MINIMUM_STOPPED_REMAINDER_NANOS = SoundEffectListener.DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS;

    private static final int NO_ATTACK = -ATTACK_INTERVAL;

    /**
     * Shows one notification at the journal's play step: pings the minimap for an attack, plays the pack sound and shows the message.
     */
    private final class Notification implements TickEffect {
        private final @NotNull String sound;
        private final @NotNull String message;

        private final @Nullable MinimapPingKind ping;
        private final int pingX;
        private final int pingY;

        private @Nullable PlayingSound playing;

        private Notification(@NotNull String sound, @NotNull String message) {
            this(sound, message, null, 0, 0);
        }

        private Notification(@NotNull String sound, @NotNull String message, @Nullable MinimapPingKind ping, int pingX, int pingY) {
            this.sound   = sound;
            this.message = message;

            this.ping  = ping;
            this.pingX = pingX;
            this.pingY = pingY;

            this.playing = null;
        }

        /**
         * Plays the effect.
         * <p>
         * Pings the minimap if the notification has a ping, plays the sound and shows the message.
         */
        @Override
        public void play() {
            MinimapDisplay minimap = DemoNotifications.this.screen.getScreen().getHud().getMinimapDisplay();

            if (this.ping != null && minimap != null) {
                minimap.addPing(this.pingX, this.pingY, this.ping);
            }

            this.playing = DemoNotifications.this.demo.getSounds().play(this.sound);
            DemoNotifications.this.screen.addMessage(this.message);
        }

        /**
         * Cancels the effect after a rollback removed it from its tick, where it can still be taken back (a long sound that still plays).
         * <p>
         * Stops the sound if at least {@link #MINIMUM_STOPPED_REMAINDER_NANOS} of it is left; the message and the ping stay.
         */
        @Override
        public void cancel() {
            PlayingSound started = this.playing;

            if (started != null && started.getRemainingNanos() >= MINIMUM_STOPPED_REMAINDER_NANOS) {
                started.stop();
            }
        }
    }

    private final @NotNull DemoClient demo;
    private final @NotNull DemoGameScreen screen;

    private final @NotNull Player player;
    private final @NotNull GameView view;

    private final @NotNull TickEffects effects;

    private final @NotNull Map<@NotNull Unit, @NotNull UnitType> types;
    private final @NotNull Map<@NotNull Unit, @NotNull Integer> hitPoints;
    private final @NotNull Set<@NotNull Unit> constructing;

    private final @NotNull Set<@NotNull Unit> seen;

    private boolean started;

    private int lastAttackTick;
    private int previousAttackTick;

    /**
     * Creates a {@link DemoNotifications} instance; the first tick only takes in the units of the start.
     *
     * @param demo    the demo's shared services
     * @param screen  the screen that shows the messages
     * @param player  the person's player
     * @param view    the view of the game
     * @param effects the journal the notifications play through
     */
    public DemoNotifications(@NotNull DemoClient demo, @NotNull DemoGameScreen screen, @NotNull Player player, @NotNull GameView view,
                             @NotNull TickEffects effects) {
        this.demo   = demo;
        this.screen = screen;

        this.player = player;
        this.view   = view;

        this.effects = effects;

        this.types        = new IdentityHashMap<>();
        this.hitPoints    = new IdentityHashMap<>();
        this.constructing = new HashSet<>();

        this.seen = new HashSet<>();

        this.started = false;

        this.lastAttackTick     = NO_ATTACK;
        this.previousAttackTick = NO_ATTACK;
    }


    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Compares the person's units with the previous tick and notifies what changed.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        this.update(tick, true);
    }

    /**
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale. The game's
     * systems rebuilt their local state already.
     * <p>
     * Takes in the units of the restored game without notifying, and forgets an attack notified after the restored tick.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     */
    @Override
    public void onRestore(@NotNull Game game, int tick) {
        if (this.lastAttackTick >= this.view.getGameTime()) {
            this.lastAttackTick     = this.previousAttackTick;
            this.previousAttackTick = NO_ATTACK;
        }

        this.update(tick, false);
    }

    private void update(int tick, boolean notifying) {
        GameView gameView = this.view;
        UnitView attacked = null;

        this.seen.clear();

        for (Unit unit : gameView.getUnits()) {
            UnitView unitView = gameView.getUnitView(unit);
            UnitType type = unitView.getType();

            if (unitView.getOwner() != this.player || type == null) {
                continue;
            }

            this.seen.add(unit);

            CombatView combat = unitView.find(UnitFacets.COMBAT);
            int hitPoints = combat != null ? combat.getHitPoints() : 0;
            boolean complete = unitView.find(UnitFacets.CONSTRUCTION) == null;
            UnitType known = this.types.put(unit, type);
            Integer previousHitPoints = this.hitPoints.put(unit, hitPoints);

            if (known != type) {
                if (!complete) {
                    this.constructing.add(unit);
                } else if (this.started && notifying) {
                    this.notify(tick, unit, DemoSounds.UNIT_READY, DemoClient.getName(type) + " ready.");
                }

                continue;
            }

            if (complete && this.constructing.remove(unit) && notifying) {
                this.notify(tick, unit, DemoSounds.CONSTRUCTION_DONE, DemoClient.getName(type) + " built.");
            }

            if (attacked == null && previousHitPoints != null && hitPoints < previousHitPoints && complete) {
                attacked = unitView;
            }
        }

        this.types.keySet().retainAll(this.seen);
        this.hitPoints.keySet().retainAll(this.seen);
        this.constructing.retainAll(this.seen);

        this.started = true;

        if (notifying && attacked != null && gameView.getGameTime() - this.lastAttackTick >= ATTACK_INTERVAL) {
            Notification attack = new Notification(DemoSounds.UNDER_ATTACK, "Under attack!", ATTACK_PING, attacked.getX(), attacked.getY());

            this.previousAttackTick = this.lastAttackTick;
            this.lastAttackTick     = gameView.getGameTime();
            this.effects.submit(tick, attacked.getUnit(), DemoSounds.UNDER_ATTACK, attack);
        }
    }

    private void notify(int tick, @NotNull Unit unit, @NotNull String sound, @NotNull String message) {
        this.effects.submit(tick, unit, sound, new Notification(sound, message));
    }
}

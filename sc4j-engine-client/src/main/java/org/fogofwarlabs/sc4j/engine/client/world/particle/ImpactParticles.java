package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.event.Delivery;
import org.fogofwarlabs.sc4j.engine.event.PresentationEventBus;
import org.fogofwarlabs.sc4j.engine.event.PresentationListener;
import org.fogofwarlabs.sc4j.engine.event.Subscription;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileEndedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Plays particle styles where projectiles end: the style of the projectile's motion profile, once at the position of the end
 * ({@link ParticleSystem#play}), if the viewed player sees it. Without a viewed player every end plays; a profile without a style plays
 * nothing.
 * <p>
 * It hears the predicted ends on a presentation bus ({@link ProjectileEndedEvent}, {@link Delivery#PREDICTED}). A retracted end removes
 * its emitter with the particles, and a jump of the shown course ({@link PresentationListener#onResync}) removes all of them.
 * <p>
 * A subclass that plays something else at an end, such as another style for a projectile that did not hit, overrides {@link #play}.
 */
public class ImpactParticles implements AutoCloseable {
    /**
     * Plays the ends and takes them back.
     */
    private final class EndListener implements PresentationListener<ProjectileEndedEvent> {
        /**
         * Called at a play step with an event of a tick that ran.
         * <p>
         * Plays the end and keeps its emitter for a retraction, a resync and the close; the emitters that finished are forgotten.
         *
         * @param event the event
         */
        @Override
        public void onEvent(@NotNull ProjectileEndedEvent event) {
            ImpactParticles impacts = ImpactParticles.this;
            ParticleEmitter emitter = impacts.play(event);

            impacts.emitters.removeIf(played -> played.isStopped() && played.getParticleCount() == 0);

            if (emitter != null) {
                impacts.emitters.add(emitter);
                impacts.retractable.put(event, emitter);
            } else {
                impacts.retractable.remove(event);
            }
        }

        /**
         * Called when a rollback took back a predicted event the listener received, or changed it; the changed event comes anew.
         * <p>
         * Removes the emitter of the end with its particles.
         *
         * @param event the event the listener received
         */
        @Override
        public void onRetracted(@NotNull ProjectileEndedEvent event) {
            ImpactParticles impacts = ImpactParticles.this;
            ParticleEmitter emitter = impacts.retractable.remove(event);

            if (emitter != null) {
                impacts.emitters.remove(emitter);
                impacts.particles.removeEmitter(emitter);
            }
        }

        /**
         * Called when the shown course jumped.
         * <p>
         * Removes the emitters of every end.
         */
        @Override
        public void onResync() {
            ImpactParticles.this.removeEmitters();
        }
    }


    private final @NotNull GameView view;
    private final @NotNull ParticleSystem particles;

    private final @NotNull ContentDefinition definition;
    private final @NotNull Function<@NotNull MotionProfile, @Nullable ParticleStyle> styles;

    private final @NotNull List<@NotNull ParticleEmitter> emitters;
    private final @NotNull Map<@NotNull ProjectileEndedEvent, @NotNull ParticleEmitter> retractable;
    private final @NotNull Subscription ends;

    /**
     * Creates an {@link ImpactParticles} instance subscribed to the projectile ends of a presentation bus until it is closed.
     *
     * @param view       the game view
     * @param events     the presentation bus of the shown game
     * @param particles  the particle system of the world view, which the caller draws and closes
     * @param definition the content definition of the shown game
     * @param styles     the style of each projectile's motion profile, or {@code null} for a flight that ends without particles
     */
    public ImpactParticles(@NotNull GameView view, @NotNull PresentationEventBus events, @NotNull ParticleSystem particles,
                           @NotNull ContentDefinition definition, @NotNull Function<@NotNull MotionProfile, @Nullable ParticleStyle> styles) {
        this.view      = view;
        this.particles = particles;

        this.definition = definition;
        this.styles     = styles;

        this.emitters    = new ArrayList<>();
        this.retractable = new IdentityHashMap<>();
        this.ends        = events.addListener(ProjectileEndedEvent.TYPE, new EndListener(), Delivery.PREDICTED);
    }

    /**
     * @return the particle system the ends play in
     */
    public @NotNull ParticleSystem getParticles() {
        return this.particles;
    }


    /**
     * Plays the end of a projectile: the style of the motion profile its weapon launches ({@link WeaponProperties#PROJECTILE}), on the ground at
     * the position of the end, if the viewed player sees it.
     *
     * @param event the end
     * @return the emitter that plays, which a retraction of the end removes, or {@code null} if nothing plays
     */
    protected @Nullable ParticleEmitter play(@NotNull ProjectileEndedEvent event) {
        WeaponType weapon = event.getCredit().findWeapon();
        MotionProfile profile = weapon != null ? this.definition.getDefinition(weapon).get(WeaponProperties.PROJECTILE) : null;
        ParticleStyle style = profile != null ? this.styles.apply(profile) : null;
        Player player = this.view.findViewedPlayer();

        if (style == null || player != null && !this.view.isVisible(player, event.getX(), event.getY())) {
            return null;
        }

        return this.particles.play(style, event.getX(), event.getY(), 0);
    }

    private void removeEmitters() {
        for (int index = 0; index < this.emitters.size(); index++) {
            this.particles.removeEmitter(this.emitters.get(index));
        }

        this.emitters.clear();
        this.retractable.clear();
    }

    /**
     * Closes the subscription and removes the particles it played.
     */
    @Override
    public void close() {
        this.ends.close();
        this.removeEmitters();
    }
}

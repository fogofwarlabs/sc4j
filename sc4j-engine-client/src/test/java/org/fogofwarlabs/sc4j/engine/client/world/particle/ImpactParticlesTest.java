package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.engine.client.world.layer.ShapeWorldScenario;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.StandardPresentationEventBus;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileEndedEvent;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Verifies that {@link ImpactParticles} plays the style of a projectile's motion profile where the projectile ends, only where the viewed player
 * sees it, and follows the retractions and jumps of its presentation bus.
 */
final class ImpactParticlesTest {
    private static final @NotNull ParticleStyle SPARKS = new ParticleStyle.Builder().setBurst(4).build();
    private static final int BUDGET = 64;
    private static final long SEED = 7;

    private static final int SOURCE_X = 40;
    private static final int TARGET_X = 140;
    private static final int UNSEEN_X = 480;
    private static final int Y = 60;
    private static final int TICK_LIMIT = 400;

    /**
     * Keeps the emitters the ends play.
     */
    private static final class RecordingImpacts extends ImpactParticles {
        private final @NotNull List<@NotNull ParticleEmitter> played;

        private RecordingImpacts(@NotNull ShapeWorldScenario world, @NotNull StandardPresentationEventBus bus, @NotNull ParticleSystem particles,
                                 @NotNull Function<@NotNull MotionProfile, @Nullable ParticleStyle> styles) {
            super(world.getView(), bus, particles, world.getGame().getContentDefinition(), styles);

            this.played = new ArrayList<>();
        }

        @Override
        protected @Nullable ParticleEmitter play(@NotNull ProjectileEndedEvent event) {
            ParticleEmitter emitter = super.play(event);

            if (emitter != null) {
                this.played.add(emitter);
            }

            return emitter;
        }
    }

    /**
     * Shows a game whose owner has one unit that launches darts, with the impacts of its ends.
     */
    private static final class Range implements AutoCloseable {
        private final @NotNull ShapeWorldScenario world;
        private final @NotNull Simulation simulation;
        private final @NotNull ProjectileSystem projectiles;
        private final @NotNull Unit source;

        private final @NotNull StandardParticleSystem particles;
        private final @NotNull RecordingImpacts impacts;

        private Range(boolean ownerLocal, @NotNull Function<@NotNull MotionProfile, @Nullable ParticleStyle> styles) {
            StandardPresentationEventBus bus = new StandardPresentationEventBus();

            this.world       = new ShapeWorldScenario(ownerLocal);
            this.simulation  = new Simulation(this.world.getGame());
            this.projectiles = this.world.getGame().getSystem(ProjectileSystem.KEY);
            this.source      = this.world.spawnUnit(ShapeWorldScenario.OWNER_SLOT, this.world.getScenario().getSpearman(), SOURCE_X, Y);

            this.world.updateSight(this.source);
            bus.attach(this.simulation);

            this.particles = new StandardParticleSystem(BUDGET, SEED);
            this.impacts   = new RecordingImpacts(this.world, bus, this.particles, styles);
        }

        private @NotNull Projectile launch(int targetX) {
            Projectile projectile = this.projectiles.launch(this.world.getDart(), this.source, targetX, Y);

            Assertions.assertNotNull(projectile);

            return projectile;
        }

        private void runTick() {
            this.simulation.tick();
            this.simulation.getEffects().play();
        }

        private void runUntilEnded() {
            for (int tick = 0; tick < TICK_LIMIT && this.projectiles.getActiveCount() > 0; tick++) {
                this.runTick();
            }

            Assertions.assertEquals(0, this.projectiles.getActiveCount());
        }

        /**
         * Plays two ends in different ticks, each confirmed before the next, so that the bus hands out the second in the same event object.
         */
        private void playTwoConfirmedEnds() {
            for (int end = 0; end < 2; end++) {
                this.launch(TARGET_X);
                this.runUntilEnded();
                this.simulation.confirm(this.simulation.getTick());
            }

            Assertions.assertEquals(2, this.particles.getEmitterCount());
        }

        @Override
        public void close() {
            this.impacts.close();
        }
    }

    @Test
    void end_plays_the_style_of_the_motion_profile_at_its_position() {
        List<MotionProfile> profiles = new ArrayList<>();

        try (Range range = new Range(false, profile -> {
            profiles.add(profile);

            return SPARKS;
        })) {
            range.launch(TARGET_X);
            range.runUntilEnded();

            ParticleEmitter emitter = range.impacts.played.getFirst();

            Assertions.assertEquals(1, range.impacts.played.size());
            Assertions.assertEquals("test:dart-flight", profiles.getFirst().getId().toString());
            Assertions.assertSame(SPARKS, emitter.getStyle());
            Assertions.assertEquals(TARGET_X, emitter.getX());
            Assertions.assertEquals(Y, emitter.getY());
            Assertions.assertEquals(0, emitter.getHeight());
            Assertions.assertEquals(1, range.particles.getEmitterCount());

            range.impacts.close();

            Assertions.assertEquals(0, range.particles.getEmitterCount(), "closing removes what plays");
        }
    }

    @Test
    void close_removes_the_emitters_of_confirmed_ends() {
        try (Range range = new Range(false, profile -> SPARKS)) {
            range.playTwoConfirmedEnds();
            range.impacts.close();

            Assertions.assertEquals(0, range.particles.getEmitterCount());
        }
    }

    @Test
    void resync_removes_the_emitters_of_every_end() {
        try (Range range = new Range(false, profile -> SPARKS)) {
            range.playTwoConfirmedEnds();
            range.simulation.getEffects().setPresenting(false);
            range.runTick();
            range.simulation.getEffects().setPresenting(true);

            Assertions.assertEquals(0, range.particles.getEmitterCount());

            range.launch(TARGET_X);
            range.runUntilEnded();

            Assertions.assertEquals(1, range.particles.getEmitterCount(), "an end after the jump plays");
        }
    }

    @Test
    void end_plays_nothing_without_a_style_or_out_of_the_sight_of_the_viewed_player() {
        try (Range bare = new Range(false, profile -> null); Range seen = new Range(true, profile -> SPARKS)) {
            bare.launch(TARGET_X);
            bare.runUntilEnded();
            seen.launch(UNSEEN_X);
            seen.runUntilEnded();

            Assertions.assertEquals(0, bare.particles.getEmitterCount());
            Assertions.assertEquals(0, seen.particles.getEmitterCount());

            seen.launch(SOURCE_X + 1);
            seen.runUntilEnded();

            Assertions.assertEquals(1, seen.particles.getEmitterCount());
        }
    }

    @Test
    void rerun_keeps_an_equal_end_and_moves_a_changed_one() throws IOException {
        try (Range range = new Range(false, profile -> SPARKS)) {
            Projectile projectile = range.launch(TARGET_X);
            StateSnapshotBuffer before = new StateSnapshotBuffer();

            while (range.projectiles.getActiveCount() > 0) {
                before.capture(range.world.getGame(), true);
                range.runTick();
            }

            ParticleEmitter first = range.impacts.played.getFirst();

            range.simulation.restore(before, false);
            range.runTick();

            Assertions.assertEquals(List.of(first), range.impacts.played, "the equal end stays");
            Assertions.assertEquals(1, range.particles.getEmitterCount());

            range.simulation.restore(before, false);

            int removedX = projectile.getPositionX();

            range.projectiles.remove(projectile);
            range.runTick();

            ParticleEmitter second = range.impacts.played.getLast();

            Assertions.assertEquals(2, range.impacts.played.size());
            Assertions.assertTrue(first.isStopped(), "the retracted end is taken back");
            Assertions.assertEquals(1, range.particles.getEmitterCount());
            Assertions.assertTrue(removedX < TARGET_X);
            Assertions.assertEquals(removedX, second.getX());
        }
    }
}

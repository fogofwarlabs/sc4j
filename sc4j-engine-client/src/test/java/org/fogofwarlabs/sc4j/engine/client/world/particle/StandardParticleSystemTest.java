package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.client.world.layer.FrameTime;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Verifies that the engine default particle system lets out, moves, kills, holds, clears and draws the particles of its emitters.
 */
final class StandardParticleSystemTest {
    private static final int BUDGET = 64;
    private static final long SEED = 7;
    private static final int VIEW_SIZE = 200;

    private static @NotNull FrameTime createTime(long milliseconds, int gameTicks, boolean paused, boolean jumped) {
        FrameTime time = new FrameTime();

        time.setMilliseconds(milliseconds);
        time.setGameTicks(gameTicks);
        time.setPaused(paused);
        time.setJumped(jumped);

        return time;
    }

    private static @NotNull ViewTransform createViewport() {
        ViewTransform viewport = new ViewTransform(new SquareProjection());

        viewport.set(VIEW_SIZE, VIEW_SIZE, 0, 0, 1);

        return viewport;
    }

    @Test
    void play_should_let_out_the_burst_at_the_first_step_and_drop_the_emitter_after_its_particles_died() {
        ParticleStyle flash = new ParticleStyle.Builder().setBurst(5).setLife(0.2f, 0.2f).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        ParticleEmitter emitter = particles.play(flash, 40, 50, 0);

        Assertions.assertEquals(0, particles.getParticleCount());

        particles.advance(50);

        Assertions.assertEquals(5, emitter.getParticleCount());
        Assertions.assertTrue(emitter.isStopped());

        particles.advance(250);

        Assertions.assertEquals(0, particles.getParticleCount());
        Assertions.assertEquals(0, particles.getEmitterCount());
    }

    @Test
    void budget_limits_the_particles_over_all_emitters() {
        ParticleStyle dot = new ParticleStyle.Builder().setCapacity(8).build();
        StandardParticleSystem particles = new StandardParticleSystem(10, SEED);
        ParticleEmitter first = particles.createEmitter(dot, 1);
        ParticleEmitter second = particles.createEmitter(dot, 2);

        first.emit(8);
        second.emit(8);

        Assertions.assertEquals(8, first.getParticleCount());
        Assertions.assertEquals(2, second.getParticleCount());
        Assertions.assertEquals(10, particles.getParticleCount());
    }

    @Test
    void rate_lets_out_particles_evenly_over_time() {
        ParticleStyle stream = new ParticleStyle.Builder().setRate(10).setLife(10, 10).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        ParticleEmitter emitter = particles.createEmitter(stream, 1);

        for (int frame = 0; frame < 4; frame++) {
            particles.advance(250);
        }

        Assertions.assertEquals(10, emitter.getParticleCount());
    }

    @Test
    void distance_rate_lets_out_particles_along_the_way_the_emitter_moved() {
        ParticleStyle trail = new ParticleStyle.Builder().setDistanceRate(1).setLife(10, 10).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        StandardParticleEmitter emitter = particles.createEmitter(trail, 1);

        emitter.setPosition(100, 20, 0);
        particles.advance(50);
        emitter.setPosition(110, 20, 0);
        particles.advance(50);

        ParticleBuffer buffer = emitter.getParticles();

        Assertions.assertEquals(10, buffer.getCount());

        for (int index = 0; index < buffer.getCount(); index++) {
            Assertions.assertTrue(buffer.getX(index) > 100 && buffer.getX(index) <= 110, "x " + buffer.getX(index));
        }
    }

    @Test
    void update_should_hold_the_particles_while_the_game_is_paused_or_still_and_clear_them_after_a_jump() {
        ParticleStyle dot = new ParticleStyle.Builder().setLife(10, 10).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        StandardParticleEmitter emitter = particles.createEmitter(dot, 1);
        ParticleBuffer buffer = emitter.getParticles();

        emitter.emit(1);

        particles.update(createTime(100, 1, true, false));
        Assertions.assertEquals(0, buffer.getAge(0));

        particles.update(createTime(100, 1, false, false));
        Assertions.assertEquals(0.1f, buffer.getAge(0), 1.0e-5f);

        particles.update(createTime(100, 0, false, false));
        Assertions.assertEquals(0.2f, buffer.getAge(0), 1.0e-5f);

        particles.update(createTime(100, 0, false, false));
        Assertions.assertEquals(0.2f, buffer.getAge(0), 1.0e-5f);

        particles.update(createTime(100, 0, false, true));
        Assertions.assertEquals(0, particles.getParticleCount());
    }

    @Test
    void update_should_keep_moving_the_particles_within_a_longer_hold_time() {
        ParticleStyle dot = new ParticleStyle.Builder().setLife(10, 10).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        StandardParticleEmitter emitter = particles.createEmitter(dot, 1);
        ParticleBuffer buffer = emitter.getParticles();

        particles.setHoldMilliseconds(400);
        emitter.emit(1);

        particles.update(createTime(100, 1, false, false));

        for (int frame = 0; frame < 3; frame++) {
            particles.update(createTime(100, 0, false, false));
        }

        Assertions.assertEquals(0.4f, buffer.getAge(0), 1.0e-5f);

        particles.update(createTime(100, 0, false, false));
        Assertions.assertEquals(0.4f, buffer.getAge(0), 1.0e-5f);
    }

    @Test
    void clear_should_drop_the_played_emitters_and_keep_the_created_ones() {
        ParticleStyle smoke = new ParticleStyle.Builder().setRate(20).setLife(10, 10).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        ParticleEmitter plume = particles.createEmitter(smoke, 1);

        particles.play(smoke, 10, 10, 0);
        particles.advance(250);

        Assertions.assertEquals(2, particles.getEmitterCount());

        particles.clear();

        Assertions.assertEquals(0, particles.getParticleCount());
        Assertions.assertEquals(1, particles.getEmitterCount());
        Assertions.assertFalse(plume.isStopped());
    }

    @Test
    void remove_emitter_should_take_back_a_played_effect_with_its_particles() {
        ParticleStyle impact = new ParticleStyle.Builder().setBurst(6).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        ParticleEmitter emitter = particles.play(impact, 30, 30, 0);

        particles.advance(50);
        particles.removeEmitter(emitter);
        particles.removeEmitter(emitter);

        Assertions.assertEquals(0, particles.getParticleCount());
        Assertions.assertEquals(0, particles.getEmitterCount());
    }

    @Test
    void death_bursts_let_out_particles_where_a_particle_falls_to_the_ground() {
        ParticleStyle splash = new ParticleStyle.Builder().setLife(10, 10).build();
        ParticleStyle drop = new ParticleStyle.Builder().setRise(-100, -100).setGroundKilling(true).addDeathBurst(splash, 3).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        StandardParticleEmitter emitter = particles.createEmitter(drop, 1);

        emitter.setPosition(60, 70, 10);
        emitter.emit(1);
        particles.advance(250);

        Assertions.assertEquals(0, emitter.getParticleCount());
        Assertions.assertEquals(3, particles.getParticleCount());
    }

    @Test
    void death_bursts_of_a_style_with_an_end_go_on_after_its_duration() {
        ParticleStyle spark = new ParticleStyle.Builder().setLife(10, 10).setDuration(0.3f).build();
        ParticleStyle ember = new ParticleStyle.Builder().setLife(0.1f, 0.1f).addDeathBurst(spark, 2).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        StandardParticleEmitter emitter = particles.createEmitter(ember, 1);

        particles.advance(250);
        particles.advance(250);
        emitter.emit(1);
        particles.advance(150);

        Assertions.assertEquals(0, emitter.getParticleCount());
        Assertions.assertEquals(2, particles.getParticleCount());
    }

    @Test
    void drag_moves_the_particles_toward_the_wind() {
        ParticleStyle dust = new ParticleStyle.Builder().setLife(10, 10).addForce(new DragForce(5, 0)).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        StandardParticleEmitter emitter = particles.createEmitter(dust, 1);

        particles.setWind(20, 0);
        emitter.emit(1);

        for (int frame = 0; frame < 4; frame++) {
            particles.advance(250);
        }

        Assertions.assertEquals(20, emitter.getParticles().getVelocityX(0), 0.2f);
    }

    @Test
    void same_seed_lets_out_the_same_particles() {
        ParticleStyle spray = new ParticleStyle.Builder().setBurst(4).setSpeed(10, 40).setRise(5, 20).build();
        StandardParticleSystem first = new StandardParticleSystem(BUDGET, SEED);
        StandardParticleSystem second = new StandardParticleSystem(BUDGET, SEED);
        ParticleBuffer firstParticles = first.play(spray, 50, 50, 0).getParticles();
        ParticleBuffer secondParticles = second.play(spray, 50, 50, 0).getParticles();

        first.advance(100);
        second.advance(100);

        for (int index = 0; index < 4; index++) {
            Assertions.assertEquals(firstParticles.getX(index), secondParticles.getX(index));
            Assertions.assertEquals(firstParticles.getHeight(index), secondParticles.getHeight(index));
        }
    }

    @Test
    void draw_should_draw_each_particle_in_the_style_blend_mode_and_keep_the_canvas_state() {
        ParticleStyle smoke = new ParticleStyle.Builder().setBurst(2).build();
        ParticleStyle sparks = new ParticleStyle.Builder().setBurst(3).setAngle(0, 90).setBlendMode(BlendMode.ADDITIVE).setDrawOrder(1).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        RecordingCanvas canvas = new RecordingCanvas(VIEW_SIZE, VIEW_SIZE);

        particles.play(sparks, 50, 50, 0);
        particles.play(smoke, 60, 60, 0);
        particles.advance(50);

        canvas.begin(VIEW_SIZE, VIEW_SIZE);
        particles.draw(canvas, createViewport());

        Assertions.assertEquals(BlendMode.ALPHA_COVERAGE, canvas.getBlendMode());

        canvas.end();

        List<RecordingCanvas.Drawing> drawings = canvas.findDrawings(RecordingCanvas.Kind.TEXTURE);

        Assertions.assertEquals(5, drawings.size());
        Assertions.assertEquals(BlendMode.ALPHA_COVERAGE, drawings.get(0).getBlendMode());
        Assertions.assertEquals(BlendMode.ALPHA_COVERAGE, drawings.get(1).getBlendMode());
        Assertions.assertEquals(BlendMode.ADDITIVE, drawings.get(4).getBlendMode());
        Assertions.assertEquals(1, canvas.getUploadedTextures().size());
    }

    @Test
    void draw_should_skip_the_particles_off_the_viewport() {
        ParticleStyle dot = new ParticleStyle.Builder().setBurst(1).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        RecordingCanvas canvas = new RecordingCanvas(VIEW_SIZE, VIEW_SIZE);

        particles.play(dot, -500, -500, 0);
        particles.play(dot, 100, 100, 0);
        particles.advance(50);

        canvas.begin(VIEW_SIZE, VIEW_SIZE);
        particles.draw(canvas, createViewport());
        canvas.end();

        Assertions.assertEquals(1, canvas.findDrawings(RecordingCanvas.Kind.TEXTURE).size());
    }

    @Test
    void draw_should_keep_a_turned_particle_whose_corner_reaches_into_the_viewport() {
        ParticleStyle flake = new ParticleStyle.Builder().setBurst(1).setSize(20, 20).setAngle(45, 45).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        RecordingCanvas canvas = new RecordingCanvas(VIEW_SIZE, VIEW_SIZE);

        particles.play(flake, VIEW_SIZE + 12, 100, 0);
        particles.advance(50);

        canvas.begin(VIEW_SIZE, VIEW_SIZE);
        particles.draw(canvas, createViewport());
        canvas.end();

        Assertions.assertEquals(1, canvas.findDrawings(RecordingCanvas.Kind.TEXTURE).size());
    }

    @Test
    void close_should_remove_the_emitters_and_release_the_uploaded_sheets() {
        ParticleStyle dot = new ParticleStyle.Builder().setBurst(1).build();
        StandardParticleSystem particles = new StandardParticleSystem(BUDGET, SEED);
        RecordingCanvas canvas = new RecordingCanvas(VIEW_SIZE, VIEW_SIZE);

        particles.play(dot, 100, 100, 0);
        particles.advance(50);

        canvas.begin(VIEW_SIZE, VIEW_SIZE);
        particles.draw(canvas, createViewport());
        canvas.end();
        particles.close();

        Assertions.assertEquals(0, particles.getParticleCount());
        Assertions.assertEquals(0, particles.getEmitterCount());
        Assertions.assertEquals(canvas.getUploadedTextures(), canvas.getReleasedTextures());
    }
}

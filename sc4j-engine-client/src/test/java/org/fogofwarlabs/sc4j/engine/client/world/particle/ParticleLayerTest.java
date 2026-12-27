package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.world.layer.FrameTime;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a particle layer moves its particle system on the frame time and draws it through the viewport.
 */
final class ParticleLayerTest {
    private static final int VIEW_SIZE = 120;

    @Test
    void particle_layer_moves_and_draws_its_system() {
        ParticleStyle flash = new ParticleStyle.Builder().setBurst(4).build();
        StandardParticleSystem particles = new StandardParticleSystem(16, 1);
        RecordingCanvas canvas = new RecordingCanvas(VIEW_SIZE, VIEW_SIZE);
        ParticleLayer layer = new ParticleLayer(canvas, particles);
        FrameTime time = new FrameTime();
        ViewTransform viewport = new ViewTransform(new SquareProjection());

        particles.play(flash, 60, 60, 0);
        time.setMilliseconds(16);
        time.setGameTicks(1);
        viewport.set(VIEW_SIZE, VIEW_SIZE, 0, 0, 1);

        layer.update(time);

        canvas.begin(VIEW_SIZE, VIEW_SIZE);
        layer.draw(viewport);
        canvas.end();

        Assertions.assertEquals(4, particles.getParticleCount());
        Assertions.assertEquals(4, canvas.findDrawings(RecordingCanvas.Kind.TEXTURE).size());
    }
}

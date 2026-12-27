package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.world.layer.FrameTime;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.jetbrains.annotations.NotNull;

/**
 * Draws a {@link ParticleSystem} as one layer of a world view: updates it on the frame time and draws it through the frame's viewport, usually
 * below the fog so that the fog covers what the viewed player does not see. The owner of the system closes it.
 */
public class ParticleLayer implements WorldLayer {
    private final @NotNull Canvas canvas;
    private final @NotNull ParticleSystem particles;

    /**
     * Creates a {@link ParticleLayer} instance.
     *
     * @param canvas    the canvas the layer draws on
     * @param particles the particle system
     */
    public ParticleLayer(@NotNull Canvas canvas, @NotNull ParticleSystem particles) {
        this.canvas    = canvas;
        this.particles = particles;
    }

    /**
     * @return the particle system
     */
    public @NotNull ParticleSystem getParticles() {
        return this.particles;
    }


    /**
     * Updates the layer's timed visuals before the frame draws.
     * <p>
     * Moves the particle system on the frame time ({@link ParticleSystem#update}).
     *
     * @param time the time of the frame, filled again for the next frame
     */
    @Override
    public void update(@NotNull FrameTime time) {
        this.particles.update(time);
    }

    /**
     * Draws the layer for a frame.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        this.particles.draw(this.canvas, viewport);
    }
}

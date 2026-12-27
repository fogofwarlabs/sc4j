package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.world.layer.FrameTime;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the particle emitters of a world view ({@link ParticleEmitter}), moves them on the frame time and draws them; the engine default is
 * {@link StandardParticleSystem}. Particles are a display of the client: the system reads nothing of the game and changes nothing of it, and
 * nothing of it is in the game's state or snapshots.
 * <p>
 * A {@link ParticleLayer} puts a system into a world view's layer list, and presentation listeners start the effects: for example a listener
 * of a post event plays a style where the event happened ({@link #play}) and removes the emitter when a rollback retracts the event.
 * <p>
 * The system lets at most its budget of particles live at once over all its emitters, beside the capacity of each emitter. Its wind is the
 * motion of the air that drag forces move the particles toward ({@link DragForce}).
 */
public interface ParticleSystem extends AutoCloseable {
    /**
     * @return the most particles that live at once over all emitters
     */
    int getBudget();

    /**
     * @return the number of living particles over all emitters
     */
    int getParticleCount();

    /**
     * @return the number of emitters
     */
    int getEmitterCount();

    /**
     * @return the wind's world x speed in world units per second
     */
    float getWindX();

    /**
     * @return the wind's world y speed in world units per second
     */
    float getWindY();

    /**
     * Sets the wind the particles drift in.
     *
     * @param windX the world x speed in world units per second
     * @param windY the world y speed in world units per second
     */
    void setWind(float windX, float windY);


    /**
     * Creates an emitter of a style at the origin of the world, which runs until the style's duration passed, it is stopped or it is removed.
     *
     * @param style the style of the particles
     * @param seed  the seed of the emitter's random values
     * @return the created {@link ParticleEmitter} instance
     */
    @NotNull ParticleEmitter createEmitter(@NotNull ParticleStyle style, long seed);

    /**
     * Plays a style once at a point: creates an emitter there that lets out the style's burst at its first step and its rate for the style's
     * duration, then stops; it stops after the burst if it lets out nothing over time. The system drops it once its last particle died. An
     * emitter of a style without end runs until it is stopped or removed.
     *
     * @param style  the style of the particles
     * @param x      the world x
     * @param y      the world y of the ground under the point
     * @param height the height of the point over the ground in world units
     * @return the created {@link ParticleEmitter} instance, to move, stop or remove
     */
    @NotNull ParticleEmitter play(@NotNull ParticleStyle style, float x, float y, float height);

    /**
     * Removes an emitter with its particles; an emitter of another system or one removed or dropped before is ignored.
     *
     * @param emitter the emitter
     */
    void removeEmitter(@NotNull ParticleEmitter emitter);

    /**
     * Kills every particle of every emitter and drops the emitters that play a style once ({@link #play}) and the stopped ones.
     */
    void clear();

    /**
     * Moves the emitters by the time of a frame: the game's pause holds every particle where it is, and a jump of the game's time clears the
     * particles ({@link #clear}).
     *
     * @param time the time of the frame
     */
    void update(@NotNull FrameTime time);

    /**
     * Draws the particles of every emitter in its style's blend mode; the canvas's state is the same after the drawing as before.
     *
     * @param canvas   the canvas the system draws on, the same for every frame
     * @param viewport the frame's viewport
     */
    void draw(@NotNull Canvas canvas, @NotNull ViewTransform viewport);


    /**
     * Disposes resources: removes every emitter and releases what the system uploaded.
     */
    @Override
    void close();
}

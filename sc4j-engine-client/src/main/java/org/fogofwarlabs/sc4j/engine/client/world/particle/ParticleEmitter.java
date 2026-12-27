package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

/**
 * Lets out particles of a style ({@link ParticleStyle}) at a point of the world and moves them: at its rate, along the way it moves, in
 * bursts ({@link #emit}) or all of them. An emitter belongs to the {@link ParticleSystem} that created it, which moves and draws it.
 * <p>
 * An emitter runs until the style's duration passed or it is stopped ({@link #stop}); a stopped emitter lets out no more particles, and its
 * system drops it once its last particle died. The rate, the scales, the opacity and the tint may change every frame: the scales apply to the
 * particles born after the change, the opacity and the tint to every particle.
 */
public interface ParticleEmitter {
    /**
     * @return the style of the particles
     */
    @NotNull ParticleStyle getStyle();

    /**
     * @return the number of living particles
     */
    int getParticleCount();

    /**
     * @return {@code true} if the emitter lets out no more particles, {@code false} otherwise
     */
    boolean isStopped();

    /**
     * @return the world x of the point the particles are born at
     */
    float getX();

    /**
     * @return the world y of the ground under the point the particles are born at
     */
    float getY();

    /**
     * @return the height of the point the particles are born at over the ground in world units
     */
    float getHeight();

    /**
     * Sets the point the particles are born at; a style with a distance rate lets out particles along the way to it at the next step.
     *
     * @param x      the world x
     * @param y      the world y of the ground under the point
     * @param height the height of the point over the ground in world units
     */
    void setPosition(float x, float y, float height);

    /**
     * @return the particles let out per second
     */
    float getRate();

    /**
     * Sets the number of particles let out per second.
     *
     * @param rate the particles per second, {@code 0} to let out none
     */
    void setRate(float rate);

    /**
     * @return the multiple of the style's sizes and of its shape for the particles born from now on
     */
    float getSizeScale();

    /**
     * Sets the multiple of the style's sizes and of its shape for the particles born from now on.
     *
     * @param sizeScale the multiple
     */
    void setSizeScale(float sizeScale);

    /**
     * @return the multiple of the style's start speeds and of its ceiling for the particles born from now on
     */
    float getSpeedScale();

    /**
     * Sets the multiple of the style's start speeds and of its ceiling for the particles born from now on.
     *
     * @param speedScale the multiple
     */
    void setSpeedScale(float speedScale);

    /**
     * @return the share of their alpha every particle shows, {@code 0} to {@code 1}
     */
    float getOpacity();

    /**
     * Sets the share of their alpha every particle shows.
     *
     * @param opacity the share, {@code 0} to {@code 1}; a value outside is clamped
     */
    void setOpacity(float opacity);

    /**
     * @return the colour multiplied with every particle's colour, packed {@code 0xRRGGBBAA}
     */
    int getTint();

    /**
     * Sets the colour multiplied with every particle's colour, for example the shade of the fog over the emitter.
     *
     * @param tint the tint, packed {@code 0xRRGGBBAA}
     */
    void setTint(int tint);


    /**
     * Lets out a number of particles at once, as many as the emitter and its system have room for; a stopped emitter lets out none.
     *
     * @param count the number of particles
     */
    void emit(int count);

    /**
     * Runs the emitter ahead by a time in the wind of its system, so that a steady emitter shows its full stream at once.
     *
     * @param seconds the time in seconds
     */
    void prewarm(float seconds);

    /**
     * Stops the emitter: it lets out no more particles, and its system drops it once its last particle died.
     */
    void stop();

    /**
     * Kills every particle and forgets the particles that were due.
     */
    void clear();
}

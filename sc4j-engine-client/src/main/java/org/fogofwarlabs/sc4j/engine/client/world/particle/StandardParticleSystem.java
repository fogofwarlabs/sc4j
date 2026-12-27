package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasState;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.world.layer.FrameTime;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Engine default {@link ParticleSystem}: keeps {@link StandardParticleEmitter}s in their drawing order, moves them on the real time of the
 * frames while the shown game runs and draws them with the canvas's state, each emitter in its style's blend mode.
 * <p>
 * The system holds every particle while the game is paused, and from its hold time on in which the game ran no tick, by default
 * {@value #DEFAULT_HOLD_MILLISECONDS} milliseconds, such as while a network game waits; a jump of the game's time clears the particles. A
 * frame time longer than {@value #LONGEST_FRAME_MILLISECONDS} milliseconds counts as that long, and the system moves its emitters in steps of
 * at most {@value #LONGEST_STEP_MILLISECONDS} milliseconds, so that the motion is the same at every frame rate.
 * <p>
 * The death bursts of a style come from one emitter per burst style that the system creates with the first emitter of the style, and again
 * once that emitter was removed; it runs whatever its style's duration. The system uploads the picture of each sheet on the first drawing of
 * it, sampled linearly, and releases it when it is closed.
 */
public class StandardParticleSystem implements ParticleSystem {
    /**
     * The longest frame time the system moves its particles by, in milliseconds.
     */
    public static final long LONGEST_FRAME_MILLISECONDS = 250;
    /**
     * The longest step the system moves its particles by at once, in milliseconds.
     */
    public static final long LONGEST_STEP_MILLISECONDS = 50;
    /**
     * The default time without a game tick from which the system holds its particles, in milliseconds.
     */
    public static final long DEFAULT_HOLD_MILLISECONDS = 150;

    private static final float MILLISECONDS_PER_SECOND = 1000;


    private final int budget;
    private final @NotNull SplittableRandom seeds;

    private final @NotNull List<@NotNull StandardParticleEmitter> emitters;
    private final @NotNull Map<ParticleStyle, StandardParticleEmitter> burstEmitters;
    private final @NotNull Map<ParticleSheet, Texture> textures;
    private int particleCount;

    private float windX;
    private float windY;
    private long holdMilliseconds;
    private long stillMilliseconds;

    /**
     * Creates a {@link StandardParticleSystem} instance without emitters and wind.
     *
     * @param budget the most particles that live at once over all emitters
     * @param seed   the seed of the random values of the emitters the system creates itself ({@link #play}, death bursts)
     */
    public StandardParticleSystem(int budget, long seed) {
        this.budget = budget;
        this.seeds  = new SplittableRandom(seed);

        this.emitters      = new ArrayList<>();
        this.burstEmitters = new HashMap<>();
        this.textures      = new HashMap<>();
        this.particleCount = 0;

        this.windX             = 0;
        this.windY             = 0;
        this.holdMilliseconds  = DEFAULT_HOLD_MILLISECONDS;
        this.stillMilliseconds = 0;
    }

    /**
     * @return the most particles that live at once over all emitters
     */
    @Override
    public int getBudget() {
        return this.budget;
    }

    /**
     * @return the number of living particles over all emitters
     */
    @Override
    public int getParticleCount() {
        return this.particleCount;
    }

    /**
     * @return the number of emitters, the system's emitters of death bursts included
     */
    @Override
    public int getEmitterCount() {
        return this.emitters.size();
    }

    /**
     * @return the wind's world x speed in world units per second
     */
    @Override
    public float getWindX() {
        return this.windX;
    }

    /**
     * @return the wind's world y speed in world units per second
     */
    @Override
    public float getWindY() {
        return this.windY;
    }

    /**
     * Sets the wind the particles drift in.
     *
     * @param windX the world x speed in world units per second
     * @param windY the world y speed in world units per second
     */
    @Override
    public void setWind(float windX, float windY) {
        this.windX = windX;
        this.windY = windY;
    }

    /**
     * @return the time without a game tick from which the system holds its particles, in milliseconds
     */
    public long getHoldMilliseconds() {
        return this.holdMilliseconds;
    }

    /**
     * Sets the time without a game tick from which the system holds its particles, for example longer than the time between two ticks at the
     * slowest game speed.
     *
     * @param holdMilliseconds the time in milliseconds
     * @throws IllegalArgumentException if the time is negative
     */
    public void setHoldMilliseconds(long holdMilliseconds) {
        if (holdMilliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("The hold time of {0} milliseconds is negative.", holdMilliseconds);
        }

        this.holdMilliseconds = holdMilliseconds;
    }


    /**
     * Creates an emitter of a style at the origin of the world, which runs until the style's duration passed, it is stopped or it is removed.
     *
     * @param style the style of the particles
     * @param seed  the seed of the emitter's random values
     * @return the created {@link ParticleEmitter} instance
     */
    @Override
    public @NotNull StandardParticleEmitter createEmitter(@NotNull ParticleStyle style, long seed) {
        StandardParticleEmitter emitter = this.createStandardEmitter(style, seed, false);

        this.addEmitter(emitter);

        return emitter;
    }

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
    @Override
    public @NotNull StandardParticleEmitter play(@NotNull ParticleStyle style, float x, float y, float height) {
        StandardParticleEmitter emitter = this.createStandardEmitter(style, this.seeds.nextLong(), true);

        emitter.setPosition(x, y, height);

        this.addEmitter(emitter);

        return emitter;
    }

    /**
     * Removes an emitter with its particles; an emitter of another system or one removed or dropped before is ignored.
     *
     * @param emitter the emitter
     */
    @Override
    public void removeEmitter(@NotNull ParticleEmitter emitter) {
        if (emitter instanceof StandardParticleEmitter removed && this.emitters.remove(removed)) {
            removed.stop();
            removed.clear();
        }
    }

    /**
     * Kills every particle of every emitter and drops the emitters that play a style once ({@link #play}) and the stopped ones.
     */
    @Override
    public void clear() {
        for (int index = 0; index < this.emitters.size(); index++) {
            StandardParticleEmitter emitter = this.emitters.get(index);

            if (emitter.isPlayed()) {
                emitter.stop();
            }

            emitter.clear();
        }

        this.dropStoppedEmitters();
    }

    /**
     * Moves the emitters by the time of a frame: the game's pause holds every particle where it is, and a jump of the game's time clears the
     * particles ({@link #clear}).
     * <p>
     * Moves the emitters by the frame's real time ({@link #advance}) unless the game is paused or ran no tick for the hold time
     * ({@link #getHoldMilliseconds}).
     *
     * @param time the time of the frame
     */
    @Override
    public void update(@NotNull FrameTime time) {
        if (time.hasJumped()) {
            this.stillMilliseconds = 0;

            this.clear();

            return;
        }

        if (time.isPaused()) {
            return;
        }

        this.stillMilliseconds = time.getGameTicks() > 0 ? 0 : this.stillMilliseconds + time.getMilliseconds();

        if (this.stillMilliseconds < this.holdMilliseconds) {
            this.advance(time.getMilliseconds());
        }
    }

    /**
     * Moves every emitter by a time, at most {@value #LONGEST_FRAME_MILLISECONDS} milliseconds, in steps of at most
     * {@value #LONGEST_STEP_MILLISECONDS} milliseconds, then drops the stopped emitters without particles.
     *
     * @param milliseconds the time in milliseconds
     */
    public void advance(long milliseconds) {
        long remaining = Math.min(Math.max(0, milliseconds), LONGEST_FRAME_MILLISECONDS);

        while (remaining > 0) {
            long step = Math.min(remaining, LONGEST_STEP_MILLISECONDS);
            float seconds = step / MILLISECONDS_PER_SECOND;

            for (int index = 0; index < this.emitters.size(); index++) {
                this.emitters.get(index).update(seconds);
            }

            remaining -= step;
        }

        this.dropStoppedEmitters();
    }

    /**
     * Draws the particles of every emitter in its style's blend mode; the canvas's state is the same after the drawing as before.
     * <p>
     * Draws the emitters in their drawing order: by their styles' draw order, the same order in the order they were created.
     *
     * @param canvas   the canvas the system draws on, the same for every frame
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull Canvas canvas, @NotNull ViewTransform viewport) {
        for (int index = 0; index < this.emitters.size(); index++) {
            StandardParticleEmitter emitter = this.emitters.get(index);

            if (emitter.getParticleCount() == 0) {
                continue;
            }

            ParticleStyle style = emitter.getStyle();
            Texture texture = this.findTexture(canvas, style.getSheet());

            CanvasState state = canvas.save();

            try {
                canvas.setBlendMode(style.getBlendMode());

                emitter.draw(canvas, texture, viewport);
            } finally {
                state.close();
            }
        }
    }

    /**
     * Creates the emitter of {@link #createEmitter}, {@link #play} and the death bursts; the system adds it.
     *
     * @param style  the style of the particles
     * @param seed   the seed of the emitter's random values
     * @param played whether the emitter plays the style once
     * @return the created {@link StandardParticleEmitter} instance
     */
    protected @NotNull StandardParticleEmitter createStandardEmitter(@NotNull ParticleStyle style, long seed, boolean played) {
        return new StandardParticleEmitter(this, style, seed, played);
    }

    /**
     * Takes room for one particle from the budget.
     *
     * @return {@code true} if the budget had room, {@code false} otherwise
     */
    boolean reserve() {
        if (this.particleCount >= this.budget) {
            return false;
        }

        this.particleCount++;

        return true;
    }

    /**
     * Gives the room of particles that died back to the budget.
     *
     * @param released the number of particles
     */
    void release(int released) {
        this.particleCount -= released;
    }

    /**
     * Lets out the death bursts of a style at the place a particle of it died.
     *
     * @param style  the style of the dying particle
     * @param x      the world x
     * @param y      the world y of the ground
     * @param height the height over the ground in world units
     */
    void burstDeath(@NotNull ParticleStyle style, float x, float y, float height) {
        List<ParticleStyle.DeathBurst> deathBursts = style.getDeathBursts();

        for (int index = 0; index < deathBursts.size(); index++) {
            ParticleStyle.DeathBurst deathBurst = deathBursts.get(index);

            this.findBurstEmitter(deathBurst.getStyle()).emitAt(deathBurst.getCount(), x, y, height);
        }
    }

    /**
     * Adds an emitter in its drawing order, after the emitters of the same or a lower draw order, with the emitters of its style's death bursts
     * the system does not have yet.
     */
    private void addEmitter(@NotNull StandardParticleEmitter emitter) {
        int order = emitter.getStyle().getDrawOrder();
        int position = this.emitters.size();

        while (position > 0 && this.emitters.get(position - 1).getStyle().getDrawOrder() > order) {
            position--;
        }

        this.emitters.add(position, emitter);

        for (ParticleStyle.DeathBurst deathBurst : emitter.getStyle().getDeathBursts()) {
            this.findBurstEmitter(deathBurst.getStyle());
        }
    }

    /**
     * Finds the emitter the death bursts of a style come from, creating and adding it if the system has none or it was removed.
     */
    private @NotNull StandardParticleEmitter findBurstEmitter(@NotNull ParticleStyle style) {
        StandardParticleEmitter emitter = this.burstEmitters.get(style);

        if (emitter != null && !emitter.isStopped()) {
            return emitter;
        }

        StandardParticleEmitter created = this.createStandardEmitter(style, this.seeds.nextLong(), false);

        created.holdEmission();

        this.burstEmitters.put(style, created);
        this.addEmitter(created);

        return created;
    }

    /**
     * Drops the stopped emitters without particles.
     */
    private void dropStoppedEmitters() {
        this.emitters.removeIf(emitter -> emitter.isStopped() && emitter.getParticleCount() == 0);
    }

    /**
     * Finds the texture of a sheet, uploading its picture on the first call.
     */
    private @NotNull Texture findTexture(@NotNull Canvas canvas, @NotNull ParticleSheet sheet) {
        Texture texture = this.textures.get(sheet);

        if (texture != null) {
            return texture;
        }

        Picture picture = sheet.getPicture();
        int[] colors = new int[picture.getWidth() * picture.getHeight()];

        picture.getColor().copyValues(0, 0, picture.getWidth(), picture.getHeight(), colors, 0);

        Texture uploaded = canvas.uploadTexture(picture.getWidth(), picture.getHeight(), colors, TextureSampling.LINEAR);

        this.textures.put(sheet, uploaded);

        return uploaded;
    }


    /**
     * Disposes resources: removes every emitter and releases what the system uploaded.
     */
    @Override
    public void close() {
        for (int index = 0; index < this.emitters.size(); index++) {
            StandardParticleEmitter emitter = this.emitters.get(index);

            emitter.stop();
            emitter.clear();
        }

        this.emitters.clear();
        this.burstEmitters.clear();

        for (Texture texture : this.textures.values()) {
            texture.close();
        }

        this.textures.clear();
    }
}

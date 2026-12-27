package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasState;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.SplittableRandom;

/**
 * Engine default {@link ParticleEmitter} of a {@link StandardParticleSystem}: keeps its particles in a {@link ParticleBuffer} of the style's
 * capacity from its creation, so that a frame allocates nothing, and draws them from the oldest to the youngest.
 * <p>
 * A particle is born only while both the emitter and its system have room. A particle born within a step starts the share of the step it is
 * late, so that a steady rate shows no steps. The emitter draws its random values from its own seed and reads nothing of the game, so that its
 * particles are the same for the same seed and steps.
 */
public class StandardParticleEmitter implements ParticleEmitter {
    private static final float PREWARM_STEP = 0.05f;
    private static final float HALF = 0.5f;

    private static final int BYTE_MASK = 0xFF;
    private static final int RED_SHIFT = 24;
    private static final int GREEN_SHIFT = 16;
    private static final int BLUE_SHIFT = 8;
    private static final float BYTE_RANGE = 255;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;


    private final @NotNull StandardParticleSystem system;
    private final @NotNull ParticleStyle style;
    private final @NotNull SplittableRandom random;
    private final boolean played;

    private final @NotNull ParticleBuffer particles;

    private float x;
    private float y;
    private float height;
    private float lastX;
    private float lastY;
    private float lastHeight;

    private float rate;
    private float sizeScale;
    private float speedScale;
    private float opacity;
    private int tint;

    private boolean started;
    private boolean burstDue;
    private boolean held;
    private boolean stopped;
    private float elapsed;
    private float pendingTime;
    private float pendingDistance;

    /**
     * Creates a {@link StandardParticleEmitter} instance at the origin of the world with the style's rate; its system adds it.
     *
     * @param system the system the emitter belongs to
     * @param style  the style of the particles
     * @param seed   the seed of the emitter's random values
     * @param played whether the emitter plays the style once ({@link ParticleSystem#play}) and stops after its burst without a rate
     */
    protected StandardParticleEmitter(@NotNull StandardParticleSystem system, @NotNull ParticleStyle style, long seed, boolean played) {
        this.system = system;
        this.style  = style;
        this.random = new SplittableRandom(seed);
        this.played = played;

        this.particles = new ParticleBuffer(style.getCapacity());

        this.x          = 0;
        this.y          = 0;
        this.height     = 0;
        this.lastX      = 0;
        this.lastY      = 0;
        this.lastHeight = 0;

        this.rate       = style.getRate();
        this.sizeScale  = 1;
        this.speedScale = 1;
        this.opacity    = 1;
        this.tint       = OPAQUE_WHITE;

        this.started         = false;
        this.burstDue        = true;
        this.held            = false;
        this.stopped         = false;
        this.elapsed         = 0;
        this.pendingTime     = 0;
        this.pendingDistance = 0;
    }

    /**
     * @return the system the emitter belongs to
     */
    public @NotNull StandardParticleSystem getSystem() {
        return this.system;
    }

    /**
     * @return the style of the particles
     */
    @Override
    public @NotNull ParticleStyle getStyle() {
        return this.style;
    }

    /**
     * @return {@code true} if the emitter plays its style once ({@link ParticleSystem#play}), {@code false} otherwise
     */
    public boolean isPlayed() {
        return this.played;
    }

    /**
     * @return the living particles
     */
    public @NotNull ParticleBuffer getParticles() {
        return this.particles;
    }

    /**
     * @return the number of living particles
     */
    @Override
    public int getParticleCount() {
        return this.particles.count;
    }

    /**
     * @return {@code true} if the emitter lets out no more particles, {@code false} otherwise
     */
    @Override
    public boolean isStopped() {
        return this.stopped;
    }

    /**
     * @return the world x of the point the particles are born at
     */
    @Override
    public float getX() {
        return this.x;
    }

    /**
     * @return the world y of the ground under the point the particles are born at
     */
    @Override
    public float getY() {
        return this.y;
    }

    /**
     * @return the height of the point the particles are born at over the ground in world units
     */
    @Override
    public float getHeight() {
        return this.height;
    }

    /**
     * Sets the point the particles are born at; a style with a distance rate lets out particles along the way to it at the next step.
     *
     * @param x      the world x
     * @param y      the world y of the ground under the point
     * @param height the height of the point over the ground in world units
     */
    @Override
    public void setPosition(float x, float y, float height) {
        this.x      = x;
        this.y      = y;
        this.height = height;

        if (!this.started) {
            this.lastX      = x;
            this.lastY      = y;
            this.lastHeight = height;
        }
    }

    /**
     * @return the particles let out per second
     */
    @Override
    public float getRate() {
        return this.rate;
    }

    /**
     * Sets the number of particles let out per second.
     *
     * @param rate the particles per second, {@code 0} to let out none
     */
    @Override
    public void setRate(float rate) {
        this.rate = Math.max(0, rate);
    }

    /**
     * @return the multiple of the style's sizes and of its shape for the particles born from now on
     */
    @Override
    public float getSizeScale() {
        return this.sizeScale;
    }

    /**
     * Sets the multiple of the style's sizes and of its shape for the particles born from now on.
     *
     * @param sizeScale the multiple
     */
    @Override
    public void setSizeScale(float sizeScale) {
        this.sizeScale = sizeScale;
    }

    /**
     * @return the multiple of the style's start speeds and of its ceiling for the particles born from now on
     */
    @Override
    public float getSpeedScale() {
        return this.speedScale;
    }

    /**
     * Sets the multiple of the style's start speeds and of its ceiling for the particles born from now on.
     *
     * @param speedScale the multiple
     */
    @Override
    public void setSpeedScale(float speedScale) {
        this.speedScale = speedScale;
    }

    /**
     * @return the share of their alpha every particle shows, {@code 0} to {@code 1}
     */
    @Override
    public float getOpacity() {
        return this.opacity;
    }

    /**
     * Sets the share of their alpha every particle shows.
     *
     * @param opacity the share, {@code 0} to {@code 1}; a value outside is clamped
     */
    @Override
    public void setOpacity(float opacity) {
        this.opacity = Math.clamp(opacity, 0, 1);
    }

    /**
     * @return the colour multiplied with every particle's colour, packed {@code 0xRRGGBBAA}
     */
    @Override
    public int getTint() {
        return this.tint;
    }

    /**
     * Sets the colour multiplied with every particle's colour, for example the shade of the fog over the emitter.
     *
     * @param tint the tint, packed {@code 0xRRGGBBAA}
     */
    @Override
    public void setTint(int tint) {
        this.tint = tint;
    }


    /**
     * Lets out a number of particles at once, as many as the emitter and its system have room for; a stopped emitter lets out none.
     *
     * @param count the number of particles
     */
    @Override
    public void emit(int count) {
        this.emitAt(count, this.x, this.y, this.height);
    }

    /**
     * Runs the emitter ahead by a time in the wind of its system, so that a steady emitter shows its full stream at once.
     * <p>
     * Runs steps of {@value #PREWARM_STEP} seconds.
     *
     * @param seconds the time in seconds
     */
    @Override
    public void prewarm(float seconds) {
        for (float done = 0; done < seconds; done += PREWARM_STEP) {
            this.update(PREWARM_STEP);
        }
    }

    /**
     * Stops the emitter: it lets out no more particles, and its system drops it once its last particle died.
     */
    @Override
    public void stop() {
        this.stopped         = true;
        this.pendingTime     = 0;
        this.pendingDistance = 0;
    }

    /**
     * Kills every particle and forgets the particles that were due.
     */
    @Override
    public void clear() {
        this.system.release(this.particles.count);

        this.particles.count = 0;
        this.pendingTime     = 0;
        this.pendingDistance = 0;
    }

    /**
     * Moves the particles by a step: runs the style's forces, ages and moves the particles, kills those past their life, above their ceiling
     * or, for a style that says so, on the ground, with their death bursts, and lets out the burst at the first step and the particles the
     * rate and the distance rate make due. The emitter stops once the style's duration passed, or after its first step if it was played and
     * lets out nothing over time; an emitter its system lets out death bursts from does not stop by itself.
     *
     * @param seconds the length of the step in seconds
     */
    protected void update(float seconds) {
        ParticleStyle shown = this.style;
        ParticleBuffer buffer = this.particles;
        List<ParticleForce> forces = shown.getForces();

        for (int index = 0; index < forces.size(); index++) {
            forces.get(index).apply(this.system, buffer, seconds);
        }

        this.moveParticles(seconds);

        if (this.burstDue) {
            this.burstDue = false;

            this.emitAt(shown.getBurst(), this.x, this.y, this.height);
        }

        if (!this.stopped) {
            this.emitDue(seconds);
        }

        this.elapsed += seconds;
        this.lastX      = this.x;
        this.lastY      = this.y;
        this.lastHeight = this.height;
        this.started    = true;

        if (!this.held && (this.elapsed >= shown.getDuration() || this.played && this.rate <= 0 && shown.getDistanceRate() <= 0)) {
            this.stop();
        }
    }

    /**
     * Draws the living particles from the oldest to the youngest in the blend mode the canvas is set to, each in its ramp's colour multiplied
     * by the tint, the opacity and its fade under its ceiling; particles off the viewport and fully transparent ones are skipped.
     *
     * @param canvas   the canvas
     * @param texture  the texture of the style's sheet on the canvas's device
     * @param viewport the frame's viewport
     */
    protected void draw(@NotNull Canvas canvas, @NotNull Texture texture, @NotNull ViewTransform viewport) {
        ParticleBuffer buffer = this.particles;
        float tintAlpha = (this.tint & BYTE_MASK) / BYTE_RANGE * this.opacity;

        if (buffer.count == 0 || tintAlpha <= 0) {
            return;
        }

        ParticleStyle shown = this.style;
        ParticleSheet sheet = shown.getSheet();
        ColorRamp colors = shown.getColors();
        LifeCurve growthCurve = shown.getGrowthCurve();
        float fadeShare = shown.getFadeShare();
        float frameCycles = shown.getFrameCycles();
        float stretch = shown.getStretch();
        int frameCount = sheet.getFrameCount();
        int columnCount = sheet.getColumnCount();
        float frameWidth = 1.0f / columnCount;
        float frameHeight = 1.0f / sheet.getRowCount();
        float insetX = HALF / sheet.getPicture().getWidth();
        float insetY = HALF / sheet.getPicture().getHeight();
        float zoom = viewport.getZoom();
        int tintRed = this.tint >>> RED_SHIFT & BYTE_MASK;
        int tintGreen = this.tint >>> GREEN_SHIFT & BYTE_MASK;
        int tintBlue = this.tint >>> BLUE_SHIFT & BYTE_MASK;

        for (int index = 0; index < buffer.count; index++) {
            float share = buffer.ages[index] / buffer.lives[index];
            int color = colors.findColor(share);
            float ceiling = buffer.ceilings[index];
            float rise = buffer.heights[index] - buffer.bases[index];
            float fade = ceiling > 0 && fadeShare > 0 ? Math.clamp((1 - rise / ceiling) / fadeShare, 0, 1) : 1;
            int alpha = Math.round((color & BYTE_MASK) * tintAlpha * fade);

            if (alpha <= 0) {
                continue;
            }

            float worldX = buffer.positionsX[index];
            float worldY = buffer.positionsY[index];
            float startSize = buffer.startSizes[index];
            float size = (startSize + (buffer.endSizes[index] - startSize) * growthCurve.findValue(share)) * zoom;
            float screenX = viewport.worldToScreenX(worldX, worldY);
            float groundScreenY = viewport.worldToScreenY(worldX, worldY);
            float screenY = groundScreenY - buffer.heights[index] * zoom;
            float length = size;
            float angle = buffer.angles[index];

            if (stretch > 0) {
                float movedX = worldX + buffer.velocitiesX[index];
                float movedY = worldY + buffer.velocitiesY[index];
                float motionX = viewport.worldToScreenX(movedX, movedY) - screenX;
                float motionY = viewport.worldToScreenY(movedX, movedY) - groundScreenY - buffer.velocitiesHeight[index] * zoom;
                float motion = (float) Math.sqrt(motionX * motionX + motionY * motionY);

                if (motion > 0) {
                    length += motion * stretch;
                    angle = (float) Math.atan2(motionY, motionX);
                }
            }

            float reach = angle == 0 ? Math.max(length, size) * HALF : (float) Math.sqrt(length * length + size * size) * HALF;

            if (screenX + reach < 0 || screenY + reach < 0 || screenX - reach > viewport.getWidth() || screenY - reach > viewport.getHeight()) {
                continue;
            }

            int frame = frameCycles > 0 ? (int) (share * frameCycles * frameCount) % frameCount : buffer.frames[index];
            float left = frame % columnCount * frameWidth;
            float top = frame / columnCount * frameHeight;
            int red = (color >>> RED_SHIFT & BYTE_MASK) * tintRed / BYTE_MASK;
            int green = (color >>> GREEN_SHIFT & BYTE_MASK) * tintGreen / BYTE_MASK;
            int blue = (color >>> BLUE_SHIFT & BYTE_MASK) * tintBlue / BYTE_MASK;
            int drawn = red << RED_SHIFT | green << GREEN_SHIFT | blue << BLUE_SHIFT | Math.min(alpha, BYTE_MASK);

            if (angle == 0) {
                canvas.drawTexture(texture, screenX - length * HALF, screenY - size * HALF, length, size, left + insetX, top + insetY,
                                   left + frameWidth - insetX, top + frameHeight - insetY, drawn);
            } else {
                CanvasState state = canvas.save();

                canvas.translate(screenX, screenY);
                canvas.rotate(angle);
                canvas.drawTexture(texture, -length * HALF, -size * HALF, length, size, left + insetX, top + insetY, left + frameWidth - insetX,
                                   top + frameHeight - insetY, drawn);

                state.close();
            }
        }
    }

    /**
     * Lets out a number of particles at once at a point, as many as there is room for; a stopped emitter lets out none.
     */
    void emitAt(int count, float pointX, float pointY, float pointHeight) {
        for (int index = 0; index < count; index++) {
            if (!this.spawn(0, pointX, pointY, pointHeight)) {
                return;
            }
        }
    }

    /**
     * Lets the emitter skip the style's burst at its first step and its rate and run whatever the style's duration, for an emitter its system
     * lets out death bursts from.
     */
    void holdEmission() {
        this.burstDue = false;
        this.held     = true;
        this.rate     = 0;
    }

    /**
     * Ages and moves the particles and removes the dead ones, letting out the death bursts of each.
     */
    private void moveParticles(float seconds) {
        ParticleStyle shown = this.style;
        ParticleBuffer buffer = this.particles;
        boolean groundKilling = shown.isGroundKilling();
        boolean bursting = !shown.getDeathBursts().isEmpty();
        int kept = 0;

        for (int index = 0; index < buffer.count; index++) {
            float age = buffer.ages[index] + seconds;
            float positionX = buffer.positionsX[index] + buffer.velocitiesX[index] * seconds;
            float positionY = buffer.positionsY[index] + buffer.velocitiesY[index] * seconds;
            float positionHeight = buffer.heights[index] + buffer.velocitiesHeight[index] * seconds;
            float ceiling = buffer.ceilings[index];

            if (age >= buffer.lives[index] || ceiling > 0 && positionHeight - buffer.bases[index] >= ceiling ||
                groundKilling && positionHeight <= 0 && buffer.velocitiesHeight[index] < 0) {
                if (bursting) {
                    this.system.burstDeath(shown, positionX, positionY, Math.max(0, positionHeight));
                }

                continue;
            }

            if (kept != index) {
                buffer.move(index, kept);
            }

            buffer.ages[kept]       = age;
            buffer.positionsX[kept] = positionX;
            buffer.positionsY[kept] = positionY;
            buffer.heights[kept]    = positionHeight;
            buffer.angles[kept] += buffer.spins[kept] * seconds;

            kept++;
        }

        this.system.release(buffer.count - kept);

        buffer.count = kept;
    }

    /**
     * Lets out the particles the rate makes due over a step, each started by the time it is late, and those the distance rate makes due along
     * the way the emitter moved, each started by the share of the way still ahead.
     */
    private void emitDue(float seconds) {
        if (this.rate > 0) {
            this.pendingTime += this.rate * seconds;

            while (this.pendingTime >= 1) {
                this.pendingTime -= 1;

                if (!this.spawn(Math.min(seconds, this.pendingTime / this.rate), this.x, this.y, this.height)) {
                    this.pendingTime -= (float) Math.floor(this.pendingTime);

                    break;
                }
            }
        } else {
            this.pendingTime = 0;
        }

        float distanceRate = this.style.getDistanceRate();
        float movedX = this.x - this.lastX;
        float movedY = this.y - this.lastY;
        float movedHeight = this.height - this.lastHeight;
        float due = distanceRate * (float) Math.sqrt(movedX * movedX + movedY * movedY + movedHeight * movedHeight);

        if (due <= 0) {
            return;
        }

        float behind = this.pendingDistance;

        this.pendingDistance += due;

        for (int step = 1; step <= (int) this.pendingDistance; step++) {
            float share = (step - behind) / due;

            if (!this.spawn((1 - share) * seconds, this.lastX + movedX * share, this.lastY + movedY * share, this.lastHeight + movedHeight * share)) {
                break;
            }
        }

        this.pendingDistance -= (float) Math.floor(this.pendingDistance);
    }

    /**
     * Lets out one particle at a point that was born a time ago, if the emitter is running and it and its system have room.
     *
     * @return {@code true} if the particle was let out, {@code false} otherwise
     */
    private boolean spawn(float age, float pointX, float pointY, float pointHeight) {
        ParticleStyle shown = this.style;
        ParticleBuffer buffer = this.particles;

        if (this.stopped || buffer.count == buffer.getCapacity() || !this.system.reserve()) {
            return false;
        }

        int index = buffer.count;

        shown.getShape().place(this.random, buffer, index);

        float slowest = shown.getSlowestSpeed();
        float fastest = shown.getFastestSpeed();
        float speed = (float) Math.sqrt(slowest * slowest + (fastest * fastest - slowest * slowest) * this.random.nextDouble()) * this.speedScale;
        float velocityX = buffer.velocitiesX[index] * speed;
        float velocityY = buffer.velocitiesY[index] * speed;
        float rise = this.pick(shown.getSlowestRise(), shown.getFastestRise()) * this.speedScale;
        float size = this.pick(shown.getSmallestSize(), shown.getLargestSize()) * this.sizeScale;
        float spin = (float) Math.toRadians(this.pick(shown.getSlowestSpin(), shown.getFastestSpin()));

        buffer.positionsX[index]       = pointX + buffer.positionsX[index] * this.sizeScale + velocityX * age;
        buffer.positionsY[index]       = pointY + buffer.positionsY[index] * this.sizeScale + velocityY * age;
        buffer.heights[index]          = pointHeight + rise * age;
        buffer.velocitiesX[index]      = velocityX;
        buffer.velocitiesY[index]      = velocityY;
        buffer.velocitiesHeight[index] = rise;

        buffer.ages[index]  = age;
        buffer.lives[index] = this.pick(shown.getShortestLife(), shown.getLongestLife());

        buffer.bases[index]      = pointHeight;
        buffer.ceilings[index]   = shown.getLargestRise() * this.speedScale;
        buffer.startSizes[index] = size;
        buffer.endSizes[index]   = size * this.pick(shown.getSmallestGrowth(), shown.getLargestGrowth());
        buffer.angles[index]     = (float) Math.toRadians(this.pick(shown.getSmallestAngle(), shown.getLargestAngle()));
        buffer.spins[index]      = this.random.nextBoolean() ? spin : -spin;
        buffer.frames[index]     = shown.getFrameCycles() > 0 ? 0 : this.random.nextInt(shown.getSheet().getFrameCount());

        buffer.count++;

        return true;
    }

    /**
     * Picks a random value between two values.
     *
     * @return the value
     */
    private float pick(float lowest, float highest) {
        return lowest + (highest - lowest) * (float) this.random.nextDouble();
    }
}

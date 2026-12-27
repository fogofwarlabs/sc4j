package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the living particles of one emitter in arrays of a fixed capacity, in the order of their birth: position, velocity, age and life, and
 * how each looks. Distances are in world units, the height over the ground included, angles in radians and times in seconds.
 * <p>
 * The parts of a style ({@link EmitterShape}, {@link ParticleForce}) read and change the particles by index, from {@code 0} to
 * {@link #getCount()} exclusive. A {@link StandardParticleEmitter} moves the particles by their velocities after the forces ran, and removes
 * the killed ones; another emitter adds particles with {@link #add} and removes them with {@link #move} and {@link #truncate}.
 */
public final class ParticleBuffer {
    final float @NotNull [] positionsX;
    final float @NotNull [] positionsY;
    final float @NotNull [] heights;
    final float @NotNull [] velocitiesX;
    final float @NotNull [] velocitiesY;
    final float @NotNull [] velocitiesHeight;

    final float @NotNull [] ages;
    final float @NotNull [] lives;

    final float @NotNull [] bases;
    final float @NotNull [] ceilings;
    final float @NotNull [] startSizes;
    final float @NotNull [] endSizes;
    final float @NotNull [] angles;
    final float @NotNull [] spins;
    final int @NotNull [] frames;

    int count;

    /**
     * Creates a {@link ParticleBuffer} instance without particles.
     *
     * @param capacity the most particles the buffer holds
     */
    public ParticleBuffer(int capacity) {
        this.positionsX       = new float[capacity];
        this.positionsY       = new float[capacity];
        this.heights          = new float[capacity];
        this.velocitiesX      = new float[capacity];
        this.velocitiesY      = new float[capacity];
        this.velocitiesHeight = new float[capacity];

        this.ages  = new float[capacity];
        this.lives = new float[capacity];

        this.bases      = new float[capacity];
        this.ceilings   = new float[capacity];
        this.startSizes = new float[capacity];
        this.endSizes   = new float[capacity];
        this.angles     = new float[capacity];
        this.spins      = new float[capacity];
        this.frames     = new int[capacity];

        this.count = 0;
    }

    /**
     * @return the most particles the buffer holds
     */
    public int getCapacity() {
        return this.ages.length;
    }

    /**
     * @return the number of living particles
     */
    public int getCount() {
        return this.count;
    }

    /**
     * @param index the index of the particle
     * @return the world x of the particle
     */
    public float getX(int index) {
        return this.positionsX[index];
    }

    /**
     * @param index the index of the particle
     * @return the world y of the ground under the particle
     */
    public float getY(int index) {
        return this.positionsY[index];
    }

    /**
     * @param index the index of the particle
     * @return the height of the particle over the ground in world units
     */
    public float getHeight(int index) {
        return this.heights[index];
    }

    /**
     * Sets the position of a particle.
     *
     * @param index  the index of the particle
     * @param x      the world x
     * @param y      the world y of the ground under the particle
     * @param height the height over the ground in world units
     */
    public void setPosition(int index, float x, float y, float height) {
        this.positionsX[index] = x;
        this.positionsY[index] = y;
        this.heights[index]    = height;
    }

    /**
     * @param index the index of the particle
     * @return the world x speed of the particle in world units per second
     */
    public float getVelocityX(int index) {
        return this.velocitiesX[index];
    }

    /**
     * @param index the index of the particle
     * @return the world y speed of the particle in world units per second
     */
    public float getVelocityY(int index) {
        return this.velocitiesY[index];
    }

    /**
     * @param index the index of the particle
     * @return the upward speed of the particle in world units per second, negative while it falls
     */
    public float getVelocityHeight(int index) {
        return this.velocitiesHeight[index];
    }

    /**
     * Sets the velocity of a particle.
     *
     * @param index  the index of the particle
     * @param x      the world x speed in world units per second
     * @param y      the world y speed in world units per second
     * @param height the upward speed in world units per second, negative to fall
     */
    public void setVelocity(int index, float x, float y, float height) {
        this.velocitiesX[index]      = x;
        this.velocitiesY[index]      = y;
        this.velocitiesHeight[index] = height;
    }

    /**
     * @param index the index of the particle
     * @return the time the particle lived in seconds
     */
    public float getAge(int index) {
        return this.ages[index];
    }

    /**
     * Sets the time a particle lived.
     *
     * @param index the index of the particle
     * @param age   the time in seconds
     */
    public void setAge(int index, float age) {
        this.ages[index] = age;
    }

    /**
     * @param index the index of the particle
     * @return the time the particle lives in seconds
     */
    public float getLife(int index) {
        return this.lives[index];
    }

    /**
     * Sets the time a particle lives.
     *
     * @param index the index of the particle
     * @param life  the time in seconds
     */
    public void setLife(int index, float life) {
        this.lives[index] = life;
    }

    /**
     * @param index the index of the particle
     * @return the height over the ground the particle's ceiling counts from in world units
     */
    public float getBase(int index) {
        return this.bases[index];
    }

    /**
     * @param index the index of the particle
     * @return the rise over its base at which the particle dies in world units, {@code 0} for none
     */
    public float getCeiling(int index) {
        return this.ceilings[index];
    }

    /**
     * Sets the ceiling of a particle.
     *
     * @param index   the index of the particle
     * @param base    the height over the ground the ceiling counts from in world units
     * @param ceiling the rise over the base at which the particle dies in world units, {@code 0} for none
     */
    public void setCeiling(int index, float base, float ceiling) {
        this.bases[index]    = base;
        this.ceilings[index] = ceiling;
    }

    /**
     * @param index the index of the particle
     * @return the size of the particle at its birth in world units
     */
    public float getStartSize(int index) {
        return this.startSizes[index];
    }

    /**
     * @param index the index of the particle
     * @return the size of the particle at the end of its life in world units
     */
    public float getEndSize(int index) {
        return this.endSizes[index];
    }

    /**
     * Sets the sizes of a particle.
     *
     * @param index     the index of the particle
     * @param startSize the size at its birth in world units
     * @param endSize   the size at the end of its life in world units
     */
    public void setSizes(int index, float startSize, float endSize) {
        this.startSizes[index] = startSize;
        this.endSizes[index]   = endSize;
    }

    /**
     * @param index the index of the particle
     * @return the angle of the particle in radians, clockwise on the screen
     */
    public float getAngle(int index) {
        return this.angles[index];
    }

    /**
     * Sets the angle of a particle.
     *
     * @param index the index of the particle
     * @param angle the angle in radians, clockwise on the screen
     */
    public void setAngle(int index, float angle) {
        this.angles[index] = angle;
    }

    /**
     * @param index the index of the particle
     * @return the turn of the particle in radians per second, clockwise on the screen
     */
    public float getSpin(int index) {
        return this.spins[index];
    }

    /**
     * Sets the turn of a particle.
     *
     * @param index the index of the particle
     * @param spin  the turn in radians per second, clockwise on the screen
     */
    public void setSpin(int index, float spin) {
        this.spins[index] = spin;
    }

    /**
     * @param index the index of the particle
     * @return the sheet frame of the particle, used when its style does not cycle the frames over the life
     */
    public int getFrame(int index) {
        return this.frames[index];
    }

    /**
     * Sets the sheet frame of a particle.
     *
     * @param index the index of the particle
     * @param frame the frame, used when its style does not cycle the frames over the life
     */
    public void setFrame(int index, int frame) {
        this.frames[index] = frame;
    }

    /**
     * Adds a particle after the living ones with every value {@code 0}.
     *
     * @return the index of the added particle
     * @throws IllegalStateException if the buffer is full
     */
    public int add() {
        if (this.count == this.ages.length) {
            throw Exceptions.newIllegalStateException("The particle buffer of capacity {0} is full.", this.ages.length);
        }

        int index = this.count;

        this.setPosition(index, 0, 0, 0);
        this.setVelocity(index, 0, 0, 0);

        this.ages[index]  = 0;
        this.lives[index] = 0;

        this.setCeiling(index, 0, 0);
        this.setSizes(index, 0, 0);

        this.angles[index] = 0;
        this.spins[index]  = 0;
        this.frames[index] = 0;

        this.count++;

        return index;
    }


    /**
     * Kills a particle: it dies at the end of the step as one past its life does, with the death bursts of its style.
     *
     * @param index the index of the particle
     */
    public void kill(int index) {
        this.lives[index] = Math.min(this.lives[index], this.ages[index]);
    }

    /**
     * Copies every value of a particle to another index, for example to close the gap of a removed particle in the order of birth.
     *
     * @param from the index of the copied particle
     * @param to   the index the particle is copied to
     */
    public void move(int from, int to) {
        this.positionsX[to]       = this.positionsX[from];
        this.positionsY[to]       = this.positionsY[from];
        this.heights[to]          = this.heights[from];
        this.velocitiesX[to]      = this.velocitiesX[from];
        this.velocitiesY[to]      = this.velocitiesY[from];
        this.velocitiesHeight[to] = this.velocitiesHeight[from];

        this.ages[to]  = this.ages[from];
        this.lives[to] = this.lives[from];

        this.bases[to]      = this.bases[from];
        this.ceilings[to]   = this.ceilings[from];
        this.startSizes[to] = this.startSizes[from];
        this.endSizes[to]   = this.endSizes[from];
        this.angles[to]     = this.angles[from];
        this.spins[to]      = this.spins[from];
        this.frames[to]     = this.frames[from];
    }

    /**
     * Keeps the first particles and removes the others.
     *
     * @param count the number of kept particles
     * @throws IllegalArgumentException if the number is negative or above the number of living particles
     */
    public void truncate(int count) {
        if (count < 0 || count > this.count) {
            throw Exceptions.newIllegalArgumentException("The particle buffer of {0} particles cannot keep {1}.", this.count, count);
        }

        this.count = count;
    }
}

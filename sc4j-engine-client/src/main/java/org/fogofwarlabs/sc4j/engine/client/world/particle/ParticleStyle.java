package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds how the particles of an emitter are let out, born, move and look; built with a {@link Builder}. Distances are in world units, the
 * height over the ground included, times in seconds and angles in degrees. A style holds no device resource, so one style serves every
 * emitter and system.
 * <p>
 * Emission: an emitter lets out the style's burst at its first step, then its rate per second and its distance rate per world unit it moved,
 * until the style's duration passed. Its shape ({@link EmitterShape}) places each particle around the emitter and gives its ground direction.
 * <p>
 * Birth: a particle takes a life, a ground speed along its direction, a rise, an angle, a spin in either direction, a size and a growth, each
 * picked between the two values of its range.
 * <p>
 * Life: the forces ({@link ParticleForce}) change the velocities each step, in the order they were added. The particle grows from its size to
 * its size times its growth along the growth curve ({@link LifeCurve}), takes its colour and alpha from the colour ramp ({@link ColorRamp}),
 * turns at its spin and dies at the end of its life, above its ceiling or, if the style says so, on reaching the ground. Each dying particle
 * lets out the style's death bursts at its place.
 * <p>
 * Look: a particle shows a frame of the sheet ({@link ParticleSheet}), one picked at birth or the frames played over the life, in the blend
 * mode of the style; a stretch draws it longer along its motion. Emitters of styles of a lower draw order are drawn first.
 * <p>
 * A style is also a resource ({@link #RESOURCE_TYPE}), which a pack defines in a file ({@link ParticleStyleLoader}).
 */
public final class ParticleStyle {
    /**
     * The resource type of the particle styles.
     */
    public static final @NotNull ResourceType<ParticleStyle> RESOURCE_TYPE = new ResourceType<>("particle style", ParticleStyle.class);

    private static final int DEFAULT_CAPACITY = 32;
    private static final float DEFAULT_SIZE = 32;

    /**
     * Holds one death burst of a style: the particles of another style let out where a particle dies.
     */
    public static final class DeathBurst {
        private final @NotNull ParticleStyle style;
        private final int count;

        private DeathBurst(@NotNull ParticleStyle style, int count) {
            this.style = style;
            this.count = count;
        }

        /**
         * @return the style of the particles let out
         */
        public @NotNull ParticleStyle getStyle() {
            return this.style;
        }

        /**
         * @return the number of particles let out per dying particle
         */
        public int getCount() {
            return this.count;
        }
    }

    /**
     * Builds {@link ParticleStyle} instances. Every value starts at that of a white soft dot that fades out over a second where it is born.
     */
    public static final class Builder {
        private int capacity;
        private float rate;
        private float distanceRate;
        private int burst;
        private float duration;
        private @NotNull EmitterShape shape;

        private float shortestLife;
        private float longestLife;
        private float slowestSpeed;
        private float fastestSpeed;
        private float slowestRise;
        private float fastestRise;
        private float smallestAngle;
        private float largestAngle;
        private float slowestSpin;
        private float fastestSpin;
        private float smallestSize;
        private float largestSize;
        private float smallestGrowth;
        private float largestGrowth;

        private @NotNull ColorRamp colors;
        private @NotNull LifeCurve growthCurve;
        private final @NotNull List<@NotNull ParticleForce> forces;
        private float largestRise;
        private float fadeShare;
        private boolean groundKilling;

        private @NotNull ParticleSheet sheet;
        private float frameCycles;
        private @NotNull BlendMode blendMode;
        private float stretch;
        private int drawOrder;

        private final @NotNull List<@NotNull DeathBurst> deathBursts;

        /**
         * Creates a {@link Builder} instance.
         */
        public Builder() {
            this.capacity     = DEFAULT_CAPACITY;
            this.rate         = 0;
            this.distanceRate = 0;
            this.burst        = 0;
            this.duration     = Float.POSITIVE_INFINITY;
            this.shape        = PointShape.ALL_DIRECTIONS;

            this.shortestLife   = 1;
            this.longestLife    = 1;
            this.slowestSpeed   = 0;
            this.fastestSpeed   = 0;
            this.slowestRise    = 0;
            this.fastestRise    = 0;
            this.smallestAngle  = 0;
            this.largestAngle   = 0;
            this.slowestSpin    = 0;
            this.fastestSpin    = 0;
            this.smallestSize   = DEFAULT_SIZE;
            this.largestSize    = DEFAULT_SIZE;
            this.smallestGrowth = 1;
            this.largestGrowth  = 1;

            this.colors        = ColorRamp.WHITE_FADING;
            this.growthCurve   = LifeCurve.LINEAR;
            this.forces        = new ArrayList<>();
            this.largestRise   = 0;
            this.fadeShare     = 0;
            this.groundKilling = false;

            this.sheet       = ParticleSheet.SOFT_DOT;
            this.frameCycles = 0;
            this.blendMode   = BlendMode.ALPHA_COVERAGE;
            this.stretch     = 0;
            this.drawOrder   = 0;

            this.deathBursts = new ArrayList<>();
        }

        /**
         * Sets the most particles an emitter of the style keeps alive.
         *
         * @param capacity the number of particles
         * @return this instance for chaining
         */
        public @NotNull Builder setCapacity(int capacity) {
            this.capacity = capacity;

            return this;
        }

        /**
         * Sets the number of particles an emitter of the style lets out per second until the emitter sets another.
         *
         * @param rate the particles per second
         * @return this instance for chaining
         */
        public @NotNull Builder setRate(float rate) {
            this.rate = rate;

            return this;
        }

        /**
         * Sets the number of particles an emitter lets out per world unit it moves, along the way it moved: a trail behind a moving emitter.
         *
         * @param distanceRate the particles per world unit
         * @return this instance for chaining
         */
        public @NotNull Builder setDistanceRate(float distanceRate) {
            this.distanceRate = distanceRate;

            return this;
        }

        /**
         * Sets the number of particles an emitter lets out at once at its first step.
         *
         * @param burst the number of particles
         * @return this instance for chaining
         */
        public @NotNull Builder setBurst(int burst) {
            this.burst = burst;

            return this;
        }

        /**
         * Sets the time an emitter of the style lets out particles before it stops.
         *
         * @param duration the time in seconds, {@link Float#POSITIVE_INFINITY} to let out particles until it is stopped
         * @return this instance for chaining
         */
        public @NotNull Builder setDuration(float duration) {
            this.duration = duration;

            return this;
        }

        /**
         * Sets where around an emitter the particles are born and in which ground direction they start.
         *
         * @param shape the shape
         * @return this instance for chaining
         */
        public @NotNull Builder setShape(@NotNull EmitterShape shape) {
            this.shape = shape;

            return this;
        }

        /**
         * Sets the range of the life of a particle.
         *
         * @param shortest the shortest life in seconds
         * @param longest  the longest life in seconds
         * @return this instance for chaining
         */
        public @NotNull Builder setLife(float shortest, float longest) {
            this.shortestLife = shortest;
            this.longestLife  = longest;

            return this;
        }

        /**
         * Sets the range of the ground speed at which a particle starts along its direction, spread evenly over the area between the two speeds.
         *
         * @param slowest the slowest speed in world units per second
         * @param fastest the fastest speed in world units per second
         * @return this instance for chaining
         */
        public @NotNull Builder setSpeed(float slowest, float fastest) {
            this.slowestSpeed = slowest;
            this.fastestSpeed = fastest;

            return this;
        }

        /**
         * Sets the range of the upward speed at which a particle starts.
         *
         * @param slowest the slowest rise in world units per second, negative to start falling
         * @param fastest the fastest rise in world units per second
         * @return this instance for chaining
         */
        public @NotNull Builder setRise(float slowest, float fastest) {
            this.slowestRise = slowest;
            this.fastestRise = fastest;

            return this;
        }

        /**
         * Sets the range of the angle at which a particle is drawn at birth, clockwise on the screen.
         *
         * @param smallest the smallest angle in degrees
         * @param largest  the largest angle in degrees
         * @return this instance for chaining
         */
        public @NotNull Builder setAngle(float smallest, float largest) {
            this.smallestAngle = smallest;
            this.largestAngle  = largest;

            return this;
        }

        /**
         * Sets the range of the speed at which a particle turns, in either direction.
         *
         * @param slowest the slowest spin in degrees per second
         * @param fastest the fastest spin in degrees per second
         * @return this instance for chaining
         */
        public @NotNull Builder setSpin(float slowest, float fastest) {
            this.slowestSpin = slowest;
            this.fastestSpin = fastest;

            return this;
        }

        /**
         * Sets the range of the size of a particle at birth: the drawn width and height of its frame.
         *
         * @param smallest the smallest size in world units
         * @param largest  the largest size in world units
         * @return this instance for chaining
         */
        public @NotNull Builder setSize(float smallest, float largest) {
            this.smallestSize = smallest;
            this.largestSize  = largest;

            return this;
        }

        /**
         * Sets the range of the size of a particle at death as a multiple of its size at birth.
         *
         * @param smallest the smallest multiple
         * @param largest  the largest multiple
         * @return this instance for chaining
         */
        public @NotNull Builder setGrowth(float smallest, float largest) {
            this.smallestGrowth = smallest;
            this.largestGrowth  = largest;

            return this;
        }

        /**
         * Sets the colour and alpha of a particle over its life.
         *
         * @param colors the colour ramp
         * @return this instance for chaining
         */
        public @NotNull Builder setColors(@NotNull ColorRamp colors) {
            this.colors = colors;

            return this;
        }

        /**
         * Sets the share of its growth a particle has reached over its life, {@code 0} at birth to {@code 1} at death.
         *
         * @param growthCurve the curve
         * @return this instance for chaining
         */
        public @NotNull Builder setGrowthCurve(@NotNull LifeCurve growthCurve) {
            this.growthCurve = growthCurve;

            return this;
        }

        /**
         * Adds a force that changes the velocities of the particles each step, after the forces added before it.
         *
         * @param force the force
         * @return this instance for chaining
         */
        public @NotNull Builder addForce(@NotNull ParticleForce force) {
            this.forces.add(force);

            return this;
        }

        /**
         * Sets the height above its birth at which a particle dies, and the top share of that height over which it fades out.
         *
         * @param largestRise the height in world units, or {@code 0} for no limit
         * @param fadeShare   the share of the height, {@code 0} to {@code 1}
         * @return this instance for chaining
         */
        public @NotNull Builder setCeiling(float largestRise, float fadeShare) {
            this.largestRise = largestRise;
            this.fadeShare   = fadeShare;

            return this;
        }

        /**
         * Sets whether a particle dies when it falls to the ground.
         *
         * @param groundKilling whether reaching the ground kills a particle
         * @return this instance for chaining
         */
        public @NotNull Builder setGroundKilling(boolean groundKilling) {
            this.groundKilling = groundKilling;

            return this;
        }

        /**
         * Sets the pictures of the particles.
         *
         * @param sheet the sheet
         * @return this instance for chaining
         */
        public @NotNull Builder setSheet(@NotNull ParticleSheet sheet) {
            this.sheet = sheet;

            return this;
        }

        /**
         * Sets how a particle shows the frames of the sheet: {@code 0} for one frame picked at birth, or the number of times it plays the
         * frames in order over its life.
         *
         * @param frameCycles the number of plays, {@code 0} for one frame
         * @return this instance for chaining
         */
        public @NotNull Builder setFrameCycles(float frameCycles) {
            this.frameCycles = frameCycles;

            return this;
        }

        /**
         * Sets how the particles combine with what is drawn below them.
         *
         * @param blendMode the blend mode, such as {@link BlendMode#ADDITIVE} for fire, sparks and flashes
         * @return this instance for chaining
         */
        public @NotNull Builder setBlendMode(@NotNull BlendMode blendMode) {
            this.blendMode = blendMode;

            return this;
        }

        /**
         * Sets how much longer a particle is drawn along its motion on the screen: the distance it moves in that time, added to its size.
         *
         * @param stretch the time in seconds, {@code 0} to draw it square
         * @return this instance for chaining
         */
        public @NotNull Builder setStretch(float stretch) {
            this.stretch = stretch;

            return this;
        }

        /**
         * Sets the order in which emitters of the style are drawn: a lower order first, the same order in the order the emitters were created.
         *
         * @param drawOrder the order
         * @return this instance for chaining
         */
        public @NotNull Builder setDrawOrder(int drawOrder) {
            this.drawOrder = drawOrder;

            return this;
        }

        /**
         * Adds a death burst: a number of particles of another style let out where each particle of this style dies.
         *
         * @param style the style of the particles let out
         * @param count the number of particles per dying particle
         * @return this instance for chaining
         */
        public @NotNull Builder addDeathBurst(@NotNull ParticleStyle style, int count) {
            this.deathBursts.add(new DeathBurst(style, count));

            return this;
        }

        /**
         * Builds a {@link ParticleStyle} instance with the values of the builder.
         *
         * @return the built {@link ParticleStyle} instance
         * @throws IllegalArgumentException if a count, rate, time or share is out of range, a range falls or a life, size or growth is not positive
         */
        public @NotNull ParticleStyle build() {
            if (this.capacity <= 0 || this.rate < 0 || this.distanceRate < 0 || this.burst < 0 || !(this.duration >= 0) ||
                this.shortestLife <= 0 || this.slowestSpeed < 0 || this.smallestSize <= 0 || this.smallestGrowth <= 0 ||
                this.longestLife < this.shortestLife || this.fastestSpeed < this.slowestSpeed || this.fastestRise < this.slowestRise ||
                this.largestAngle < this.smallestAngle || this.fastestSpin < this.slowestSpin || this.largestSize < this.smallestSize ||
                this.largestGrowth < this.smallestGrowth || this.largestRise < 0 || !(this.fadeShare >= 0 && this.fadeShare <= 1) ||
                this.frameCycles < 0 || this.stretch < 0) {
                throw Exceptions.newIllegalArgumentException("The particle style of capacity {0} has a value out of range.", this.capacity);
            }

            for (DeathBurst deathBurst : this.deathBursts) {
                if (deathBurst.count <= 0) {
                    throw Exceptions.newIllegalArgumentException("The death burst of {0} particles is not positive.", deathBurst.count);
                }
            }

            return new ParticleStyle(this);
        }
    }


    private final int capacity;
    private final float rate;
    private final float distanceRate;
    private final int burst;
    private final float duration;
    private final @NotNull EmitterShape shape;

    private final float shortestLife;
    private final float longestLife;
    private final float slowestSpeed;
    private final float fastestSpeed;
    private final float slowestRise;
    private final float fastestRise;
    private final float smallestAngle;
    private final float largestAngle;
    private final float slowestSpin;
    private final float fastestSpin;
    private final float smallestSize;
    private final float largestSize;
    private final float smallestGrowth;
    private final float largestGrowth;

    private final @NotNull ColorRamp colors;
    private final @NotNull LifeCurve growthCurve;
    private final @NotNull List<@NotNull ParticleForce> forces;
    private final float largestRise;
    private final float fadeShare;
    private final boolean groundKilling;

    private final @NotNull ParticleSheet sheet;
    private final float frameCycles;
    private final @NotNull BlendMode blendMode;
    private final float stretch;
    private final int drawOrder;

    private final @NotNull List<@NotNull DeathBurst> deathBursts;

    private ParticleStyle(@NotNull Builder builder) {
        this.capacity     = builder.capacity;
        this.rate         = builder.rate;
        this.distanceRate = builder.distanceRate;
        this.burst        = builder.burst;
        this.duration     = builder.duration;
        this.shape        = builder.shape;

        this.shortestLife   = builder.shortestLife;
        this.longestLife    = builder.longestLife;
        this.slowestSpeed   = builder.slowestSpeed;
        this.fastestSpeed   = builder.fastestSpeed;
        this.slowestRise    = builder.slowestRise;
        this.fastestRise    = builder.fastestRise;
        this.smallestAngle  = builder.smallestAngle;
        this.largestAngle   = builder.largestAngle;
        this.slowestSpin    = builder.slowestSpin;
        this.fastestSpin    = builder.fastestSpin;
        this.smallestSize   = builder.smallestSize;
        this.largestSize    = builder.largestSize;
        this.smallestGrowth = builder.smallestGrowth;
        this.largestGrowth  = builder.largestGrowth;

        this.colors        = builder.colors;
        this.growthCurve   = builder.growthCurve;
        this.forces        = List.copyOf(builder.forces);
        this.largestRise   = builder.largestRise;
        this.fadeShare     = builder.fadeShare;
        this.groundKilling = builder.groundKilling;

        this.sheet       = builder.sheet;
        this.frameCycles = builder.frameCycles;
        this.blendMode   = builder.blendMode;
        this.stretch     = builder.stretch;
        this.drawOrder   = builder.drawOrder;

        this.deathBursts = List.copyOf(builder.deathBursts);
    }

    /**
     * @return the most particles an emitter of the style keeps alive
     */
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * @return the particles per second an emitter of the style starts with
     */
    public float getRate() {
        return this.rate;
    }

    /**
     * @return the particles an emitter lets out per world unit it moves
     */
    public float getDistanceRate() {
        return this.distanceRate;
    }

    /**
     * @return the number of particles an emitter lets out at its first step
     */
    public int getBurst() {
        return this.burst;
    }

    /**
     * @return the time in seconds an emitter lets out particles before it stops, {@link Float#POSITIVE_INFINITY} for no end
     */
    public float getDuration() {
        return this.duration;
    }

    /**
     * @return where around an emitter the particles are born and in which ground direction they start
     */
    public @NotNull EmitterShape getShape() {
        return this.shape;
    }

    /**
     * @return the shortest life in seconds
     */
    public float getShortestLife() {
        return this.shortestLife;
    }

    /**
     * @return the longest life in seconds
     */
    public float getLongestLife() {
        return this.longestLife;
    }

    /**
     * @return the slowest start ground speed in world units per second
     */
    public float getSlowestSpeed() {
        return this.slowestSpeed;
    }

    /**
     * @return the fastest start ground speed in world units per second
     */
    public float getFastestSpeed() {
        return this.fastestSpeed;
    }

    /**
     * @return the slowest start rise in world units per second
     */
    public float getSlowestRise() {
        return this.slowestRise;
    }

    /**
     * @return the fastest start rise in world units per second
     */
    public float getFastestRise() {
        return this.fastestRise;
    }

    /**
     * @return the smallest angle at birth in degrees
     */
    public float getSmallestAngle() {
        return this.smallestAngle;
    }

    /**
     * @return the largest angle at birth in degrees
     */
    public float getLargestAngle() {
        return this.largestAngle;
    }

    /**
     * @return the slowest spin in degrees per second
     */
    public float getSlowestSpin() {
        return this.slowestSpin;
    }

    /**
     * @return the fastest spin in degrees per second
     */
    public float getFastestSpin() {
        return this.fastestSpin;
    }

    /**
     * @return the smallest size at birth in world units
     */
    public float getSmallestSize() {
        return this.smallestSize;
    }

    /**
     * @return the largest size at birth in world units
     */
    public float getLargestSize() {
        return this.largestSize;
    }

    /**
     * @return the smallest size at death as a multiple of the size at birth
     */
    public float getSmallestGrowth() {
        return this.smallestGrowth;
    }

    /**
     * @return the largest size at death as a multiple of the size at birth
     */
    public float getLargestGrowth() {
        return this.largestGrowth;
    }

    /**
     * @return the colour and alpha of a particle over its life
     */
    public @NotNull ColorRamp getColors() {
        return this.colors;
    }

    /**
     * @return the share of its growth a particle has reached over its life
     */
    public @NotNull LifeCurve getGrowthCurve() {
        return this.growthCurve;
    }

    /**
     * @return the forces in the order they run, unmodifiable
     */
    public @NotNull List<@NotNull ParticleForce> getForces() {
        return this.forces;
    }

    /**
     * @return the height above its birth at which a particle dies in world units, {@code 0} for no limit
     */
    public float getLargestRise() {
        return this.largestRise;
    }

    /**
     * @return the top share of the largest rise over which a particle fades out
     */
    public float getFadeShare() {
        return this.fadeShare;
    }

    /**
     * @return {@code true} if a particle dies when it falls to the ground, {@code false} otherwise
     */
    public boolean isGroundKilling() {
        return this.groundKilling;
    }

    /**
     * @return the pictures of the particles
     */
    public @NotNull ParticleSheet getSheet() {
        return this.sheet;
    }

    /**
     * @return the number of times a particle plays the frames over its life, {@code 0} for one frame picked at birth
     */
    public float getFrameCycles() {
        return this.frameCycles;
    }

    /**
     * @return how the particles combine with what is drawn below them
     */
    public @NotNull BlendMode getBlendMode() {
        return this.blendMode;
    }

    /**
     * @return the time in seconds of motion a particle is drawn longer by, {@code 0} for square
     */
    public float getStretch() {
        return this.stretch;
    }

    /**
     * @return the order in which emitters of the style are drawn, lower first
     */
    public int getDrawOrder() {
        return this.drawOrder;
    }

    /**
     * @return the death bursts, unmodifiable
     */
    public @NotNull List<@NotNull DeathBurst> getDeathBursts() {
        return this.deathBursts;
    }
}

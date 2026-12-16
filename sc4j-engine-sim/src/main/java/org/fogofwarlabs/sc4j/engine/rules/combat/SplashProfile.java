package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.ValueCodec;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Describes the splash of a weapon: rings around the point of a hit, each a radius in world units and the share in percent of the hit's damage a
 * unit within it takes. The rings are ordered by growing radius; a unit takes the share of the first ring that reaches it, and nothing beyond the
 * last ring. A weapon without rings ({@link #NONE}) hits only its target. A data file writes an array of rings,
 * {@code [{"radius": 6, "percent": 100}, {"radius": 12, "percent": 50}]}.
 */
public final class SplashProfile {
    /**
     * The profile of a weapon without splash.
     */
    public static final @NotNull SplashProfile NONE = new SplashProfile(new int[0], new int[0]);

    /**
     * Mixes a splash profile into the state hash and writes it to the state snapshot: the radii, then the percents.
     */
    public static final @NotNull ValueCodec<SplashProfile> CODEC = new ValueCodec<>() {
        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull SplashProfile value) {
            hash.mixArray(value.radii);
            hash.mixArray(value.percents);
        }

        @Override
        public boolean canCaptureConcurrently() {
            return true;
        }

        @Override
        public void writeValue(@NotNull StateSnapshotWriter writer, @NotNull SplashProfile value) {
            writer.writeInt(value.radii.length);
            writer.writeInts(value.radii);
            writer.writeInts(value.percents);
        }

        @Override
        public @NotNull SplashProfile readValue(@NotNull StateSnapshotReader reader) throws IOException {
            int ringCount = reader.readCount(RING_SNAPSHOT_SIZE);
            int[] radii = new int[ringCount];
            int[] percents = new int[ringCount];

            reader.readInts(radii);
            reader.readInts(percents);

            return new SplashProfile(radii, percents);
        }
    };

    private static final @NotNull String RADIUS_FIELD = "radius";
    private static final @NotNull String PERCENT_FIELD = "percent";
    /**
     * The number of fields of a ring in a data file.
     */
    private static final int RING_FIELD_COUNT = 2;

    /**
     * The fewest bytes of one ring in the state snapshot: its radius and its percent.
     */
    private static final int RING_SNAPSHOT_SIZE = 2 * Integer.BYTES;

    /**
     * Builds {@link SplashProfile} instances.
     */
    public static final class Builder {
        private int @NotNull [] radii;
        private int @NotNull [] percents;

        /**
         * Creates a {@link Builder} instance without rings.
         */
        public Builder() {
            this.radii    = new int[0];
            this.percents = new int[0];
        }

        /**
         * Adds a ring outside the rings added before it.
         *
         * @param radius  the radius in world units, above the radius of the previous ring
         * @param percent the share in percent of the damage a unit within the ring takes, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the radius is not above the previous one or below {@code 0}, or the share is negative
         */
        public @NotNull Builder addRing(int radius, int percent) {
            int previous = this.radii.length > 0 ? this.radii[this.radii.length - 1] : -1;

            if (radius <= previous || percent < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid splash ring: radius {0} after {1}, {2} percent", radius, previous, percent);
            }

            this.radii    = Arrays.copyOf(this.radii, this.radii.length + 1);
            this.percents = Arrays.copyOf(this.percents, this.percents.length + 1);

            this.radii[this.radii.length - 1]       = radius;
            this.percents[this.percents.length - 1] = percent;

            return this;
        }

        /**
         * Builds a {@link SplashProfile} instance from the added rings.
         *
         * @return the built {@link SplashProfile} instance
         */
        public @NotNull SplashProfile build() {
            return this.radii.length == 0 ? NONE : new SplashProfile(this.radii.clone(), this.percents.clone());
        }
    }

    /**
     * Reads a profile from a data file: an array of rings, each an object of {@code radius} and {@code percent}.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids, unused
     * @return the profile
     * @throws IOException if the value is not such an array or the rings are not ordered by growing radius
     */
    public static @NotNull SplashProfile readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        List<?> rings = JsonObjectReader.toArray(value, location);
        Builder builder = new Builder();

        for (int index = 0; index < rings.size(); index++) {
            String ringLocation = JsonObjectReader.getElementLocation(location, index);
            JsonObjectReader ring = JsonObjectReader.of(rings.get(index), ringLocation);

            if (ring.getNames().size() != RING_FIELD_COUNT) {
                throw Exceptions.newIOException("{0}: expected a ring of radius and percent.", ringLocation);
            }

            try {
                builder.addRing(ring.getInt(RADIUS_FIELD), ring.getInt(PERCENT_FIELD));
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "{0}: {1}", ringLocation, exception.getMessage());
            }
        }

        return builder.build();
    }


    private final int @NotNull [] radii;
    private final int @NotNull [] percents;

    private SplashProfile(int @NotNull [] radii, int @NotNull [] percents) {
        this.radii    = radii;
        this.percents = percents;
    }

    /**
     * @return the number of rings
     */
    public int getRingCount() {
        return this.radii.length;
    }

    /**
     * Returns the radius of a ring.
     *
     * @param ring the ring index, from the innermost
     * @return the radius in world units
     * @throws IndexOutOfBoundsException if the index is outside the rings
     */
    public int getRadius(int ring) {
        return this.radii[ring];
    }

    /**
     * Returns the share of a ring.
     *
     * @param ring the ring index, from the innermost
     * @return the share in percent
     * @throws IndexOutOfBoundsException if the index is outside the rings
     */
    public int getPercent(int ring) {
        return this.percents[ring];
    }

    /**
     * @return {@code true} if the profile has no ring, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.radii.length == 0;
    }

    /**
     * @return the radius of the outermost ring, {@code 0} without rings
     */
    public int getOuterRadius() {
        return this.radii.length > 0 ? this.radii[this.radii.length - 1] : 0;
    }

    /**
     * Returns the share of the damage a unit at a distance from the point of the hit takes. Allocates nothing.
     *
     * @param distanceSquared the square of the distance in world units
     * @return the share in percent of the first ring that reaches the distance, {@code 0} beyond the last ring
     */
    public int getPercentAt(long distanceSquared) {
        for (int ring = 0; ring < this.radii.length; ring++) {
            long radius = this.radii[ring];

            if (distanceSquared <= radius * radius) {
                return this.percents[ring];
            }
        }

        return 0;
    }
}

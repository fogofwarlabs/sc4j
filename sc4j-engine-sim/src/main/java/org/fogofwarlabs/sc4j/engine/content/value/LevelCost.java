package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.ValueCodec;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the cost of each level of something researched in levels, such as an upgrade: one {@link LevelCurve} per resource kind; a kind without a
 * curve costs {@code 0} at every level. The value is immutable; the entries keep the order they were added in. A data file writes an object
 * from resource kind ids to curves, {@code {"gold": {"first": 100, "increment": 50}}}.
 */
public final class LevelCost {
    /**
     * The cost of nothing at every level.
     */
    public static final @NotNull LevelCost NONE = new LevelCost(List.of(), List.of());

    /**
     * Mixes a level cost into the state hash and writes it to the state snapshot: the entry count, then each resource kind with its curve
     * ({@link LevelCurve#CODEC}).
     */
    public static final @NotNull ValueCodec<LevelCost> CODEC = new ValueCodec<>() {
        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull LevelCost value) {
            hash.mix(value.kinds.size());

            for (int index = 0; index < value.kinds.size(); index++) {
                hash.mix(ContentType.hashOf(value.kinds.get(index)));
                LevelCurve.CODEC.contributeStateHash(hash, value.curves.get(index));
            }
        }

        @Override
        public boolean canCaptureConcurrently() {
            return true;
        }

        @Override
        public void writeValue(@NotNull StateSnapshotWriter writer, @NotNull LevelCost value) {
            writer.writeInt(value.kinds.size());

            for (int index = 0; index < value.kinds.size(); index++) {
                writer.writeType(value.kinds.get(index));
                LevelCurve.CODEC.writeValue(writer, value.curves.get(index));
            }
        }

        @Override
        public @NotNull LevelCost readValue(@NotNull StateSnapshotReader reader) throws IOException {
            int count = reader.readCount(ENTRY_SNAPSHOT_SIZE);
            List<ResourceKind> kinds = new ArrayList<>(count);
            List<LevelCurve> curves = new ArrayList<>(count);

            for (int index = 0; index < count; index++) {
                ResourceKind kind = reader.readType(ResourceKind.KIND);

                if (kind == null) {
                    throw Exceptions.newIOException("The snapshot holds a level cost without resource kind.");
                }

                kinds.add(kind);
                curves.add(LevelCurve.CODEC.readValue(reader));
            }

            return new LevelCost(List.copyOf(kinds), List.copyOf(curves));
        }
    };

    /**
     * The fewest bytes of one entry in the state snapshot: its resource kind and the form of its curve.
     */
    private static final int ENTRY_SNAPSHOT_SIZE = 2 * Integer.BYTES;

    /**
     * Builds {@link LevelCost} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull ResourceKind> kinds;
        private final @NotNull List<@NotNull LevelCurve> curves;

        /**
         * Creates a {@link Builder} instance without entries.
         */
        public Builder() {
            this.kinds  = new ArrayList<>();
            this.curves = new ArrayList<>();
        }

        /**
         * Sets the curve of one resource kind.
         *
         * @param kind  the resource kind
         * @param curve the cost of each level in that kind
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind already has a curve
         */
        public @NotNull Builder set(@NotNull ResourceKind kind, @NotNull LevelCurve curve) {
            for (ResourceKind added : this.kinds) {
                if (added == kind) {
                    throw Exceptions.newIllegalArgumentException("The resource kind {0} already has a curve.", kind);
                }
            }

            this.kinds.add(kind);
            this.curves.add(curve);

            return this;
        }

        /**
         * Builds a {@link LevelCost} instance from the added entries.
         *
         * @return the built {@link LevelCost} instance
         */
        public @NotNull LevelCost build() {
            return new LevelCost(List.copyOf(this.kinds), List.copyOf(this.curves));
        }
    }

    /**
     * Reads a level cost from a data file: an object from resource kind ids to level curves ({@link LevelCurve#readJson}).
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the resource kind ids
     * @return the level cost
     * @throws IOException if the value is not such an object, names a missing resource kind or names one resource kind twice
     */
    public static @NotNull LevelCost readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader object = JsonObjectReader.of(value, location);
        Builder builder = new Builder();

        for (Object name : object.getNames()) {
            String id = String.valueOf(name);
            String entryLocation = object.getLocation(id);
            Object curve = object.get(id);

            if (curve == null) {
                throw Exceptions.newIOException("{0}: expected a level curve, found null.", entryLocation);
            }

            ResourceKind kind = context.resolve(ResourceKind.KIND, id, entryLocation);

            if (builder.kinds.contains(kind)) {
                throw Exceptions.newIOException("{0}: the resource kind {1} is named twice.", entryLocation, kind);
            }

            builder.set(kind, LevelCurve.readJson(curve, entryLocation, context));
        }

        return builder.build();
    }


    private final @NotNull List<@NotNull ResourceKind> kinds;
    private final @NotNull List<@NotNull LevelCurve> curves;

    private LevelCost(@NotNull List<@NotNull ResourceKind> kinds, @NotNull List<@NotNull LevelCurve> curves) {
        this.kinds  = kinds;
        this.curves = curves;
    }

    /**
     * @return the number of entries
     */
    public int getCount() {
        return this.kinds.size();
    }

    /**
     * Returns the resource kind of one entry.
     *
     * @param index the entry index
     * @return the resource kind
     * @throws IndexOutOfBoundsException if the index is outside the entries
     */
    public @NotNull ResourceKind getKind(int index) {
        return this.kinds.get(index);
    }

    /**
     * Returns the curve of one entry.
     *
     * @param index the entry index
     * @return the curve
     * @throws IndexOutOfBoundsException if the index is outside the entries
     */
    public @NotNull LevelCurve getCurve(int index) {
        return this.curves.get(index);
    }

    /**
     * Returns the curve of a resource kind.
     *
     * @param kind the resource kind
     * @return the curve, {@link LevelCurve#ZERO} for a kind without one
     */
    public @NotNull LevelCurve getCurve(@NotNull ResourceKind kind) {
        for (int index = 0; index < this.kinds.size(); index++) {
            if (this.kinds.get(index) == kind) {
                return this.curves.get(index);
            }
        }

        return LevelCurve.ZERO;
    }

    /**
     * Returns the amount of a resource kind that a level costs.
     *
     * @param kind  the resource kind
     * @param level the level, at least {@code 1}
     * @return the amount
     * @throws IllegalArgumentException if the level is below {@code 1}
     */
    public int getAmount(@NotNull ResourceKind kind, int level) {
        return this.getCurve(kind).getValue(level);
    }
}

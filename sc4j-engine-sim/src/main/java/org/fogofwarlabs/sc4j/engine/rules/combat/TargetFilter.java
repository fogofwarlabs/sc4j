package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.column.ValueCodec;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.property.TypeSetProperty;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.*;

/**
 * Selects the units a weapon may hit: by their type, the movement layers a target may move on (any layer when none is listed), the tags a target
 * must have, the tags of which it must have at least one (a tag-or-tag condition, such as organic or mechanical; no condition when none is
 * listed) and the tags it must not have; by their owner, the relations a target's owner may have to the attacker's owner ({@link TargetRelation};
 * when none is listed, the attacking system decides, the standard combat attacks enemies only); and whether the weapon may target a ground position
 * instead of a unit ({@link #isPositionTarget()}).
 * <p>
 * A filter is immutable; a system resolves it against a content ({@link #resolve}) and tests targets through the resolved form without
 * allocation. A data file writes {@code {"layers": ["ground"], "tags": [...], "anyTags": [...], "excludedTags": [...], "relations": ["enemy"],
 * "positions": true}}; every field is optional. A per-game value of a filter is hashed and snapshotted through {@link #CODEC}.
 */
public final class TargetFilter {
    /**
     * The filter that selects every unit.
     */
    public static final @NotNull TargetFilter ANY = new TargetFilter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), false);

    /**
     * Mixes a filter into the state hash and writes it to the state snapshot: the layers, the required, any and excluded tags, the relations and
     * the position flag, each set as its size and then its members in order.
     */
    public static final @NotNull ValueCodec<TargetFilter> CODEC = new ValueCodec<>() {
        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull TargetFilter value) {
            mixTypes(hash, value.layers);
            mixTypes(hash, value.requiredTags);
            mixTypes(hash, value.anyTags);
            mixTypes(hash, value.excludedTags);
            hash.mix(value.relations.size());

            for (TargetRelation relation : value.relations) {
                hash.mix(relation.ordinal());
            }

            hash.mixBoolean(value.positionTarget);
        }

        @Override
        public void writeValue(@NotNull StateSnapshotWriter writer, @NotNull TargetFilter value) {
            writeTypes(writer, value.layers);
            writeTypes(writer, value.requiredTags);
            writeTypes(writer, value.anyTags);
            writeTypes(writer, value.excludedTags);
            writer.writeInt(value.relations.size());

            for (TargetRelation relation : value.relations) {
                writer.writeInt(relation.ordinal());
            }

            writer.writeBoolean(value.positionTarget);
        }

        @Override
        public @NotNull TargetFilter readValue(@NotNull StateSnapshotReader reader) throws IOException {
            Set<MovementLayer> layers = readTypes(reader, MovementLayer.KIND);
            Set<UnitTag> requiredTags = readTypes(reader, UnitTag.KIND);
            Set<UnitTag> anyTags = readTypes(reader, UnitTag.KIND);
            Set<UnitTag> excludedTags = readTypes(reader, UnitTag.KIND);
            int relationCount = reader.readCount(Integer.BYTES);
            Set<TargetRelation> relations = EnumSet.noneOf(TargetRelation.class);

            for (int index = 0; index < relationCount; index++) {
                int ordinal = reader.readInt();

                if (ordinal < 0 || ordinal >= TargetRelation.values().length) {
                    throw Exceptions.newIOException("The snapshot holds the target relation {0}.", ordinal);
                }

                relations.add(TargetRelation.values()[ordinal]);
            }

            return new TargetFilter(layers, requiredTags, anyTags, excludedTags, Collections.unmodifiableSet(relations), reader.readBoolean());
        }
    };

    private static final @NotNull String LAYERS_FIELD = "layers";
    private static final @NotNull String TAGS_FIELD = "tags";
    private static final @NotNull String EXCLUDED_TAGS_FIELD = "excludedTags";
    private static final @NotNull String ANY_TAGS_FIELD = "anyTags";
    private static final @NotNull String RELATIONS_FIELD = "relations";
    private static final @NotNull String POSITIONS_FIELD = "positions";
    private static final @NotNull Set<@NotNull String> FIELDS = Set.of(LAYERS_FIELD, TAGS_FIELD, EXCLUDED_TAGS_FIELD, ANY_TAGS_FIELD, RELATIONS_FIELD,
                                                                       POSITIONS_FIELD);

    /**
     * Builds {@link TargetFilter} instances; a new builder selects every unit.
     */
    public static final class Builder {
        private final @NotNull Set<@NotNull MovementLayer> layers;

        private final @NotNull Set<@NotNull UnitTag> requiredTags;
        private final @NotNull Set<@NotNull UnitTag> anyTags;
        private final @NotNull Set<@NotNull UnitTag> excludedTags;

        private final @NotNull Set<@NotNull TargetRelation> relations;

        private boolean positionTarget;

        /**
         * Creates a {@link Builder} instance that selects every unit.
         */
        public Builder() {
            this.layers = new LinkedHashSet<>();

            this.requiredTags = new LinkedHashSet<>();
            this.anyTags      = new LinkedHashSet<>();
            this.excludedTags = new LinkedHashSet<>();

            this.relations = EnumSet.noneOf(TargetRelation.class);

            this.positionTarget = false;
        }

        /**
         * Adds a movement layer a target may move on; once a layer is added, a target on another layer is not selected.
         *
         * @param layer the movement layer
         * @return this instance for chaining
         */
        public @NotNull Builder addLayer(@NotNull MovementLayer layer) {
            this.layers.add(layer);

            return this;
        }

        /**
         * Adds a tag a target must have.
         *
         * @param tag the tag
         * @return this instance for chaining
         */
        public @NotNull Builder requireTag(@NotNull UnitTag tag) {
            this.requiredTags.add(tag);

            return this;
        }

        /**
         * Adds a tag of the tag-or-tag condition: once a tag is added, a target must have at least one of the added tags.
         *
         * @param tag the tag
         * @return this instance for chaining
         */
        public @NotNull Builder requireAnyTag(@NotNull UnitTag tag) {
            this.anyTags.add(tag);

            return this;
        }

        /**
         * Adds a tag a target must not have.
         *
         * @param tag the tag
         * @return this instance for chaining
         */
        public @NotNull Builder excludeTag(@NotNull UnitTag tag) {
            this.excludedTags.add(tag);

            return this;
        }

        /**
         * Adds a relation the owner of a target may have to the attacker's owner; once a relation is added, a target of another relation is not
         * selected.
         *
         * @param relation the relation
         * @return this instance for chaining
         */
        public @NotNull Builder addRelation(@NotNull TargetRelation relation) {
            this.relations.add(relation);

            return this;
        }

        /**
         * Sets whether the weapon may target a ground position instead of a unit.
         *
         * @param positionTarget whether a position is a target
         * @return this instance for chaining
         */
        public @NotNull Builder setPositionTarget(boolean positionTarget) {
            this.positionTarget = positionTarget;

            return this;
        }

        /**
         * Builds a {@link TargetFilter} instance from the current selection.
         *
         * @return the built {@link TargetFilter} instance
         */
        public @NotNull TargetFilter build() {
            Set<TargetRelation> relationCopy = EnumSet.noneOf(TargetRelation.class);

            relationCopy.addAll(this.relations);

            return new TargetFilter(copy(this.layers), copy(this.requiredTags), copy(this.anyTags), copy(this.excludedTags),
                                    Collections.unmodifiableSet(relationCopy), this.positionTarget);
        }
    }

    /**
     * Holds a filter resolved against one content: the selected layers by layer index and the tag bits by word, tested without allocation.
     */
    public static final class Resolved {
        private final boolean @NotNull [] layers;
        private final boolean anyLayer;

        private final int @NotNull [] requiredWords;
        private final int @NotNull [] anyWords;
        private final boolean anyTag;
        private final int @NotNull [] excludedWords;

        private final boolean @NotNull [] relations;
        private final boolean relationListed;

        private final boolean positionTarget;

        private Resolved(boolean @NotNull [] layers, boolean anyLayer,
                         int @NotNull [] requiredWords,
                         int @NotNull [] anyWords, boolean anyTag,
                         int @NotNull [] excludedWords,
                         boolean @NotNull [] relations, boolean relationListed,
                         boolean positionTarget) {
            this.layers   = layers;
            this.anyLayer = anyLayer;

            this.requiredWords = requiredWords;
            this.anyWords      = anyWords;
            this.anyTag        = anyTag;
            this.excludedWords = excludedWords;

            this.relations      = relations;
            this.relationListed = relationListed;

            this.positionTarget = positionTarget;
        }

        /**
         * @return {@code true} if the filter lists the relations a target's owner may have, {@code false} if the attacking system decides
         */
        public boolean isRelationListed() {
            return this.relationListed;
        }

        /**
         * @return {@code true} if the weapon may target a ground position, {@code false} otherwise
         */
        public boolean isPositionTarget() {
            return this.positionTarget;
        }


        /**
         * Tests the relation of a target's owner to the attacker's owner.
         *
         * @param relation the relation
         * @return {@code true} if the filter lists the relation or lists no relation, {@code false} otherwise
         */
        public boolean matchesRelation(@NotNull TargetRelation relation) {
            return !this.relationListed || this.relations[relation.ordinal()];
        }

        /**
         * Tests a target type.
         *
         * @param layerIndex the movement layer index of the target type in the content, or {@link TypeRegistry#NO_INDEX} for none
         * @param tags       the column of the tag sets of the unit types ({@link TypeSetProperty})
         * @param row        the row of the target type, its type index
         * @return {@code true} if the filter selects the target type, {@code false} otherwise
         */
        public boolean matches(int layerIndex, @NotNull IntColumn tags, int row) {
            if (!this.anyLayer && (layerIndex < 0 || layerIndex >= this.layers.length || !this.layers[layerIndex])) {
                return false;
            }

            int offset = row * this.requiredWords.length;
            boolean anyFound = !this.anyTag;

            for (int word = 0; word < this.requiredWords.length; word++) {
                int bits = tags.get(offset + word);

                if ((bits & this.requiredWords[word]) != this.requiredWords[word] || (bits & this.excludedWords[word]) != 0) {
                    return false;
                }

                anyFound |= (bits & this.anyWords[word]) != 0;
            }

            return anyFound;
        }
    }

    /**
     * Reads a filter from a data file: an object of the optional fields {@code layers}, {@code tags}, {@code anyTags} and {@code excludedTags},
     * each an array of content ids, {@code relations}, an array of lower-case {@link TargetRelation} names, and {@code positions}, a boolean.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids
     * @return the filter
     * @throws IOException if the value is not such an object, or names a missing type or an unknown relation
     */
    public static @NotNull TargetFilter readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader object = JsonObjectReader.of(value, location);

        for (Object name : object.getNames()) {
            if (!FIELDS.contains(String.valueOf(name))) {
                throw Exceptions.newIOException("{0}: unknown field.", object.getLocation(String.valueOf(name)));
            }
        }

        return new TargetFilter(readSet(object, LAYERS_FIELD, MovementLayer.KIND, context), readSet(object, TAGS_FIELD, UnitTag.KIND, context),
                                readSet(object, ANY_TAGS_FIELD, UnitTag.KIND, context), readSet(object, EXCLUDED_TAGS_FIELD, UnitTag.KIND, context),
                                readRelations(object), object.getBoolean(POSITIONS_FIELD, false));
    }

    private static <T extends ContentType> @NotNull Set<@NotNull T> readSet(@NotNull JsonObjectReader object, @NotNull String field,
                                                                            @NotNull ContentKind<T> kind,
                                                                            @NotNull PropertyReadContext context) throws IOException {
        if (!object.has(field)) {
            return Set.of();
        }

        List<?> ids = object.getArray(field);
        List<T> types = new ArrayList<>(ids.size());

        for (int index = 0; index < ids.size(); index++) {
            String location = JsonObjectReader.getElementLocation(object.getLocation(field), index);

            types.add(context.resolve(kind, JsonObjectReader.toText(ids.get(index), location), location));
        }

        return copy(types);
    }

    private static @NotNull Set<@NotNull TargetRelation> readRelations(@NotNull JsonObjectReader object) throws IOException {
        if (!object.has(RELATIONS_FIELD)) {
            return Set.of();
        }

        List<?> names = object.getArray(RELATIONS_FIELD);
        Set<TargetRelation> relations = EnumSet.noneOf(TargetRelation.class);

        for (int index = 0; index < names.size(); index++) {
            String location = JsonObjectReader.getElementLocation(object.getLocation(RELATIONS_FIELD), index);
            String name = JsonObjectReader.toText(names.get(index), location);
            TargetRelation found = null;

            for (TargetRelation relation : TargetRelation.values()) {
                if (relation.name().toLowerCase(Locale.ROOT).equals(name)) {
                    found = relation;
                }
            }

            if (found == null) {
                throw Exceptions.newIOException("{0}: unknown target relation {1}.", location, name);
            }

            relations.add(found);
        }

        return Collections.unmodifiableSet(relations);
    }

    private static void mixTypes(@NotNull StateHash hash, @NotNull Set<? extends ContentType> types) {
        hash.mix(types.size());

        for (ContentType type : types) {
            hash.mix(ContentType.hashOf(type));
        }
    }

    private static void writeTypes(@NotNull StateSnapshotWriter writer, @NotNull Set<? extends ContentType> types) {
        writer.writeInt(types.size());

        for (ContentType type : types) {
            writer.writeType(type);
        }
    }

    private static <T extends ContentType> @NotNull Set<@NotNull T> readTypes(@NotNull StateSnapshotReader reader, @NotNull ContentKind<T> kind) throws IOException {
        int count = reader.readCount(Integer.BYTES);
        List<T> types = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            T type = reader.readType(kind);

            if (type == null) {
                throw Exceptions.newIOException("The snapshot holds no {0} in a target filter.", kind);
            }

            types.add(type);
        }

        return copy(types);
    }

    private static <T> @NotNull Set<@NotNull T> copy(@NotNull Iterable<@NotNull T> values) {
        Set<T> copy = new LinkedHashSet<>();

        for (T value : values) {
            copy.add(value);
        }

        return Collections.unmodifiableSet(copy);
    }

    private static int @NotNull [] toWords(@NotNull Set<@NotNull UnitTag> tags, @NotNull TypeRegistry<UnitTag> registry, int wordCount) {
        int[] words = new int[wordCount];

        for (UnitTag tag : tags) {
            int index = registry.requireIndex(tag);

            words[index / TypeSetProperty.WORD_BITS] |= 1 << (index % TypeSetProperty.WORD_BITS);
        }

        return words;
    }


    private final @NotNull Set<@NotNull MovementLayer> layers;

    private final @NotNull Set<@NotNull UnitTag> requiredTags;
    private final @NotNull Set<@NotNull UnitTag> anyTags;
    private final @NotNull Set<@NotNull UnitTag> excludedTags;

    private final @NotNull Set<@NotNull TargetRelation> relations;

    private final boolean positionTarget;

    private TargetFilter(@NotNull Set<@NotNull MovementLayer> layers, @NotNull Set<@NotNull UnitTag> requiredTags,
                         @NotNull Set<@NotNull UnitTag> anyTags, @NotNull Set<@NotNull UnitTag> excludedTags,
                         @NotNull Set<@NotNull TargetRelation> relations, boolean positionTarget) {
        this.layers = layers;

        this.requiredTags = requiredTags;
        this.anyTags      = anyTags;
        this.excludedTags = excludedTags;

        this.relations = relations;

        this.positionTarget = positionTarget;
    }

    /**
     * @return the movement layers a target may move on, empty for any layer; the set cannot be changed
     */
    public @NotNull Set<@NotNull MovementLayer> getLayers() {
        return this.layers;
    }

    /**
     * @return the tags a target must have; the set cannot be changed
     */
    public @NotNull Set<@NotNull UnitTag> getRequiredTags() {
        return this.requiredTags;
    }

    /**
     * @return the tags of which a target must have at least one, empty for no such condition; the set cannot be changed
     */
    public @NotNull Set<@NotNull UnitTag> getAnyTags() {
        return this.anyTags;
    }

    /**
     * @return the tags a target must not have; the set cannot be changed
     */
    public @NotNull Set<@NotNull UnitTag> getExcludedTags() {
        return this.excludedTags;
    }

    /**
     * @return the relations a target's owner may have to the attacker's owner, empty when the attacking system decides; the set cannot be changed
     */
    public @NotNull Set<@NotNull TargetRelation> getRelations() {
        return this.relations;
    }

    /**
     * @return {@code true} if the weapon may target a ground position instead of a unit, {@code false} otherwise
     */
    public boolean isPositionTarget() {
        return this.positionTarget;
    }


    /**
     * Resolves the filter against a content, whose registries own the layer and tag indices.
     *
     * @param content the content
     * @return the resolved filter
     * @throws IllegalArgumentException if the filter names a layer or a tag that is not registered in the content
     */
    public @NotNull Resolved resolve(@NotNull TypeResolver content) {
        TypeRegistry<MovementLayer> layerRegistry = content.getTypes(MovementLayer.KIND);
        TypeRegistry<UnitTag> tagRegistry = content.getTypes(UnitTag.KIND);
        int wordCount = TypeSetProperty.getWordCount(tagRegistry.getCount());
        boolean[] selectedLayers = new boolean[layerRegistry.getCount()];
        boolean[] selectedRelations = new boolean[TargetRelation.values().length];

        for (MovementLayer layer : this.layers) {
            selectedLayers[layerRegistry.requireIndex(layer)] = true;
        }

        for (TargetRelation relation : this.relations) {
            selectedRelations[relation.ordinal()] = true;
        }

        return new Resolved(selectedLayers, this.layers.isEmpty(),
                            toWords(this.requiredTags, tagRegistry, wordCount),
                            toWords(this.anyTags, tagRegistry, wordCount), !this.anyTags.isEmpty(),
                            toWords(this.excludedTags, tagRegistry, wordCount),
                            selectedRelations, !this.relations.isEmpty(),
                            this.positionTarget);
    }

    /**
     * @return the selection, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "layers " + this.layers + ", tags " + this.requiredTags + ", any tags " + this.anyTags + ", excluded tags " + this.excludedTags +
               ", relations " + this.relations + ", positions " + this.positionTarget;
    }
}

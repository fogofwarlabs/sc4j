package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Reads the content definitions file of a standard pack into a {@link PackContent}, driven by a content schema: every registered kind is a
 * section and every registered property of the kind a field, and the animation kinds and sets of the file form its animation library
 * ({@link PackAnimationReader}). The package description gives the file format.
 * <p>
 * The reader creates the identities of every section first, so a definition may name a type that comes later in the file (a faction names its
 * worker, which is a unit type after it, an animation plays a sound type, a visual type names its animation set); a content id the file does
 * not declare names a type registered in the schema before the file was read.
 */
public final class PackContentReader implements PropertyReadContext {
    /**
     * The format number of the content file this reader understands.
     */
    public static final int FORMAT = 1;

    /**
     * The field name of the format number.
     */
    private static final @NotNull String FORMAT_FIELD = "format";
    /**
     * The field name of the declarative requirements.
     */
    private static final @NotNull String REQUIREMENTS_FIELD = "requirements";
    /**
     * The field names of a requirement condition: exactly one keyword, and {@code count} with {@code completed}.
     */
    private static final @NotNull Set<@NotNull String> CONDITION_FIELDS = Set.of("actor", "completed", "count", "anyOf");
    /**
     * The largest number of fields of a {@code completed} condition: {@code completed} and {@code count}.
     */
    private static final int COMPLETED_CONDITION_FIELD_LIMIT = 2;

    /**
     * Reads the content definitions file of a pack with the engine instructions.
     *
     * @param pack   the pack
     * @param schema the kinds and properties the file may name, and the types it may name without declaring them, usually the mod's open content registry
     * @return the content
     * @throws IOException if the pack has no content definitions file or no valid namespace, or the file cannot be read, is not a content file of the format or names a missing type or sprite sheet
     */
    public static @NotNull PackContent read(@NotNull PackAssets pack, @NotNull ContentSchema schema) throws IOException {
        return read(pack, schema, List.of());
    }

    /**
     * Reads the content definitions file of a pack with the engine instructions and the instruction types of a mod. Each call reads the file
     * again and creates new types.
     *
     * @param pack             the pack
     * @param schema           the kinds and properties the file may name, and the types it may name without declaring them, usually the mod's open content registry
     * @param instructionTypes the mod's instruction types of the animations
     * @return the content
     * @throws IllegalArgumentException if a keyword of the mod's types is used twice, by an engine type or by inline labels
     * @throws IOException              if the pack has no content definitions file or no valid namespace, or the file cannot be read, is not a content file of the format or names a missing type or sprite sheet
     */
    public static @NotNull PackContent read(@NotNull PackAssets pack, @NotNull ContentSchema schema,
                                            @NotNull List<@NotNull PackInstructionType> instructionTypes) throws IOException {
        Map<String, PackInstructionType> types = PackAnimationReader.collectInstructionTypes(instructionTypes);
        String location = pack.getSource().getLocation();
        String path = pack.getManifest().getContent();
        String namespace = pack.getManifest().getNamespace();

        if (path == null) {
            throw Exceptions.newIOException("The pack {0} has no content definitions file.", location);
        }

        if (namespace == null || !ContentId.isValidNamespace(namespace)) {
            throw Exceptions.newIOException("The pack {0} has no valid content namespace: {1}", location, namespace);
        }

        JsonObjectReader file = JsonObjectReader.parse(pack.getSource().read(path), location + "!" + path);

        return new PackContentReader(pack, namespace, schema, types).read(file);
    }

    /**
     * Returns the names a section declares: the names of its object, or its array of names.
     *
     * @param file    the content file
     * @param section the section name
     * @return the names in file order
     * @throws IOException if the section is neither an object nor an array of names
     */
    static @NotNull List<@NotNull String> getDeclaredNames(@NotNull JsonObjectReader file, @NotNull String section) throws IOException {
        if (file.get(section) instanceof List<?>) {
            return file.getTextList(section);
        }

        List<String> names = new ArrayList<>();

        for (Object name : file.getObject(section).getNames()) {
            names.add(String.valueOf(name));
        }

        return names;
    }

    private static void checkFields(@NotNull JsonObjectReader object, @NotNull Set<@NotNull String> fields) throws IOException {
        for (Object name : object.getNames()) {
            if (!fields.contains(String.valueOf(name))) {
                throw Exceptions.newIOException("{0}: unknown field.", object.getLocation(String.valueOf(name)));
            }
        }
    }


    private final @NotNull PackAssets pack;
    private final @NotNull String namespace;

    private final @NotNull ContentSchema schema;
    private final @NotNull Map<@NotNull String, @NotNull PackInstructionType> instructionTypes;

    private final @NotNull Map<@NotNull ContentKind<?>, @NotNull Map<@NotNull ContentId, @NotNull ContentType>> declared;

    private PackContentReader(@NotNull PackAssets pack, @NotNull String namespace, @NotNull ContentSchema schema,
                              @NotNull Map<@NotNull String, @NotNull PackInstructionType> instructionTypes) {
        this.pack      = pack;
        this.namespace = namespace;

        this.schema           = schema;
        this.instructionTypes = instructionTypes;

        this.declared = new LinkedHashMap<>();
    }

    /**
     * @return the namespace of the pack, the namespace of the ids the file declares and of the bare ids it names
     */
    @NotNull String getNamespace() {
        return this.namespace;
    }

    private @NotNull PackContent read(@NotNull JsonObjectReader content) throws IOException {
        int format = content.getInt(FORMAT_FIELD);

        if (format != FORMAT) {
            throw Exceptions.newIOException("{0}: unsupported content format {1}; this engine reads format {2}.", content.getLocation(),
                                            format, FORMAT);
        }

        for (Object name : content.getNames()) {
            String field = String.valueOf(name);

            if (field.equals(FORMAT_FIELD) || field.equals(REQUIREMENTS_FIELD) ||
                field.equals(AnimationKind.KIND.getName()) || field.equals(AnimationSet.KIND.getName())) {
                continue;
            }

            ContentKind<?> kind = this.schema.findKind(field);

            if (kind == null) {
                throw Exceptions.newIOException("{0}: unknown field.", content.getLocation(field));
            }

            if (!kind.isDeclarable()) {
                throw Exceptions.newIOException("{0}: the {1} cannot be declared in a content file.", content.getLocation(field), kind);
            }
        }

        List<ContentKind<?>> kinds = new ArrayList<>();

        for (ContentKind<?> kind : this.schema.getKinds()) {
            if (content.has(kind.getName())) {
                kinds.add(kind);
                this.declareTypes(kind, content);
            }
        }

        AnimationLibrary animations = null;

        if (content.has(AnimationKind.KIND.getName()) || content.has(AnimationSet.KIND.getName())) {
            animations = new PackAnimationReader(this, this.pack, this.instructionTypes).read(content);

            this.declareLibraryTypes(AnimationKind.KIND, animations.getKinds());
            this.declareLibraryTypes(AnimationProgram.KIND, animations.getPrograms());
            this.declareLibraryTypes(AnimationSet.KIND, animations.getSets());
        }

        List<PackContent.KindContent<?>> definitions = new ArrayList<>(kinds.size());

        for (ContentKind<?> kind : kinds) {
            definitions.add(this.readDefinitions(kind, content));
        }

        return new PackContent(this.namespace, definitions, this.readRequirements(content), animations);
    }

    /**
     * Parses a name that the file declares: a bare name or a content id in the namespace of the pack.
     *
     * @param name     the declared name
     * @param location the location of the name, for diagnostics
     * @return the content id
     * @throws IOException if the name is not a content id in the namespace of the pack
     */
    @NotNull ContentId declareId(@NotNull String name, @NotNull String location) throws IOException {
        ContentId id = this.parseId(name, location);

        if (!id.getNamespace().equals(this.namespace)) {
            throw Exceptions.newIOException("{0}: the id {1} is not in the namespace {2} of the pack.", location, id, this.namespace);
        }

        return id;
    }

    private void declareLibraryTypes(@NotNull ContentKind<?> kind, @NotNull TypeRegistry<?> types) {
        Map<ContentId, ContentType> declaredTypes = new LinkedHashMap<>();

        for (ContentType type : types.getTypes()) {
            declaredTypes.put(type.getId(), type);
        }

        this.declared.put(kind, declaredTypes);
    }

    private void declareTypes(@NotNull ContentKind<?> kind, @NotNull JsonObjectReader content) throws IOException {
        Map<ContentId, ContentType> types = new LinkedHashMap<>();
        String location = content.getLocation(kind.getName());

        for (String name : getDeclaredNames(content, kind.getName())) {
            ContentId id = this.declareId(name, location);

            if (types.put(id, kind.create(id)) != null) {
                throw Exceptions.newIOException("{0}: the id {1} is declared twice.", location, id);
            }
        }

        this.declared.put(kind, types);
    }

    @SuppressWarnings("unchecked")
    private <T extends ContentType> @NotNull PackContent.KindContent<T> readDefinitions(@NotNull ContentKind<T> kind,
                                                                                        @NotNull JsonObjectReader content) throws IOException {
        // The declared map of a kind holds identities the kind created.
        List<T> types = new ArrayList<>((Collection<T>) this.declared.get(kind).values());
        List<TypeDefinition<T>> definitions = new ArrayList<>(types.size());
        JsonObjectReader section = content.get(kind.getName()) instanceof List<?> ? null : content.getObject(kind.getName());

        for (String name : getDeclaredNames(content, kind.getName())) {
            TypeDefinition.Builder<T> builder = new TypeDefinition.Builder<>(kind);

            if (section != null) {
                this.readProperties(kind, section.getObject(name), builder);
            }

            definitions.add(builder.build());
        }

        return new PackContent.KindContent<>(kind, types, definitions);
    }

    private <T extends ContentType> void readProperties(@NotNull ContentKind<T> kind, @NotNull JsonObjectReader type,
                                                        TypeDefinition.@NotNull Builder<T> builder) throws IOException {
        for (Object name : type.getNames()) {
            String field = String.valueOf(name);
            TypeProperty<?> property = this.schema.findProperty(kind, field);

            if (property == null) {
                throw Exceptions.newIOException("{0}: unknown field.", type.getLocation(field));
            }

            this.readProperty(property, type.get(field), type.getLocation(field), builder);
        }
    }

    private <T extends ContentType, V> void readProperty(@NotNull TypeProperty<V> property, @Nullable Object value, @NotNull String location,
                                                         TypeDefinition.@NotNull Builder<T> builder) throws IOException {
        if (value == null) {
            if (!property.isNullable()) {
                throw Exceptions.newIOException("{0}: expected a value, found null.", location);
            }

            builder.set(property, null);

            return;
        }

        builder.set(property, property.readJson(value, location, this));
    }

    /**
     * Returns the identity a content id names: a type of the kind the file declares, or else one registered in the schema before the file
     * was read; a bare id that names no type in the namespace of the pack names the type of the engine namespace
     * ({@link ContentId#ENGINE_NAMESPACE}), such as the engine tag {@code "worker"}.
     *
     * @param <T>      the identity type
     * @param kind     the kind of the identity
     * @param text     the content id, bare in the namespace of the pack or full
     * @param location the location of the id, for diagnostics
     * @return the identity
     * @throws IOException if the text is not a content id or no identity of the kind has it
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull T resolve(@NotNull ContentKind<T> kind, @NotNull String text, @NotNull String location) throws IOException {
        ContentId id = this.parseId(text, location);
        Map<ContentId, ContentType> types = this.declared.get(kind);
        ContentType type = types != null ? types.get(id) : null;

        if (type == null) {
            type = this.findRegistered(kind, id);
        }

        if (type == null && text.indexOf(ContentId.SEPARATOR) < 0) {
            type = this.findRegistered(kind, ContentId.of(ContentId.ENGINE_NAMESPACE, text));
        }

        if (type == null) {
            throw Exceptions.newIOException("{0}: unknown id {1}.", location, id);
        }

        // The declared map of a kind and the registry of a kind hold identities of the kind.
        return (T) type;
    }

    private <T extends ContentType> @Nullable T findRegistered(@NotNull ContentKind<T> kind, @NotNull ContentId id) {
        try {
            return this.schema.getTypes(kind).find(id);
        } catch (IllegalArgumentException exception) {
            // The schema has no registry of the kind, so it has no type of the id either.
            return null;
        }
    }

    private @NotNull ContentId parseId(@NotNull String text, @NotNull String location) throws IOException {
        try {
            return ContentId.parse(text, this.namespace);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid id {1}.", location, text);
        }
    }

    private @NotNull DeclarativeRequirements readRequirements(@NotNull JsonObjectReader content) throws IOException {
        DeclarativeRequirements.Builder builder = new DeclarativeRequirements.Builder();

        if (!content.has(REQUIREMENTS_FIELD)) {
            return builder.build();
        }

        JsonObjectReader requirements = content.getObject(REQUIREMENTS_FIELD);

        for (Object name : requirements.getNames()) {
            String id = String.valueOf(name);
            UnitType type = this.resolve(UnitType.KIND, id, requirements.getLocation(id));

            builder.requireBuild(type, Requirement.allOf(this.readConditions(requirements.getArray(id), requirements.getLocation(id))));
        }

        return builder.build();
    }

    private @NotNull RequirementCondition @NotNull [] readConditions(@NotNull List<?> elements, @NotNull String location) throws IOException {
        RequirementCondition[] conditions = new RequirementCondition[elements.size()];

        for (int index = 0; index < conditions.length; index++) {
            conditions[index] = this.readCondition(JsonObjectReader.of(elements.get(index), JsonObjectReader.getElementLocation(location, index)));
        }

        return conditions;
    }

    private @NotNull RequirementCondition readCondition(@NotNull JsonObjectReader condition) throws IOException {
        checkFields(condition, CONDITION_FIELDS);

        if (condition.has("actor") && condition.getNames().size() == 1) {
            List<String> ids = condition.get("actor") instanceof String id ? List.of(id) : condition.getTextList("actor");
            UnitType[] actors = new UnitType[ids.size()];

            for (int index = 0; index < actors.length; index++) {
                actors[index] = this.resolve(UnitType.KIND, ids.get(index), condition.getLocation("actor"));
            }

            return new ActorTypeCondition(actors);
        }

        if (condition.has("completed") && condition.getNames().size() <= COMPLETED_CONDITION_FIELD_LIMIT &&
            (condition.getNames().size() == 1 || condition.has("count"))) {
            UnitType type = this.resolve(UnitType.KIND, condition.getText("completed"), condition.getLocation("completed"));

            return new CompletedUnitCondition(type, condition.getInt("count", 1));
        }

        if (condition.has("anyOf") && condition.getNames().size() == 1) {
            return new AnyOfCondition(this.readConditions(condition.getArray("anyOf"), condition.getLocation("anyOf")));
        }

        throw Exceptions.newIOException("{0}: expected one of actor, completed (with an optional count) or anyOf.", condition.getLocation());
    }
}

package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Reads the animation library that a content file declares: the animation kinds of its {@code animationKinds} section and the animation
 * sets of its {@code animationSets} section, each set with the JSON animations of its sprite sheet.
 * <p>
 * A set with animations is also one program of the same id: the sheet's animations in file order, each a label at its first instruction. An
 * animation whose name is the name of a kind of the file or of an engine kind ({@link AnimationKind#getEngineKinds()}) is that kind's animation
 * of the set; others are blocks to jump to or call. A bare name of an engine kind in {@code animationKinds} names the engine kind. An object
 * {@code {"label": name}} in an animation labels the next instruction and is no instruction itself. Labels are resolved in a first pass, so an
 * instruction may name a label that comes later; content ids that an instruction names, such as sound and visual types, resolve through the
 * content reader.
 */
final class PackAnimationReader {
    /**
     * The field of the animations of a sprite sheet definition.
     */
    static final @NotNull String ANIMATIONS_FIELD = "animations";
    /**
     * The field of an inline label.
     */
    static final @NotNull String LABEL_FIELD = "label";

    /**
     * The field of an animation set that names its sprite sheet.
     */
    private static final @NotNull String SPRITE_SHEET_FIELD = "spriteSheet";
    /**
     * The field of the frame columns of a sprite sheet definition: the number of frame numbers of its animations.
     */
    private static final @NotNull String COLUMNS_FIELD = "columns";

    /**
     * Collects the instruction types of a pack reader: the engine types and the mod's.
     *
     * @param instructionTypes the mod's instruction types
     * @return the instruction types by keyword
     * @throws IllegalArgumentException if a keyword of the mod's types is used twice, by an engine type or by inline labels
     */
    static @NotNull Map<@NotNull String, @NotNull PackInstructionType> collectInstructionTypes(@NotNull List<@NotNull PackInstructionType> instructionTypes) {
        Map<String, PackInstructionType> types = new LinkedHashMap<>();

        for (StandardInstructionType type : StandardInstructionType.values()) {
            types.put(type.getKeyword(), type);
        }

        for (PackInstructionType type : instructionTypes) {
            if (type.getKeyword().equals(LABEL_FIELD) || types.putIfAbsent(type.getKeyword(), type) != null) {
                throw Exceptions.newIllegalArgumentException("The instruction keyword {0} is already used.", type.getKeyword());
            }
        }

        return Collections.unmodifiableMap(types);
    }

    /**
     * Finds the engine kind of a bare name in {@code animationKinds}.
     *
     * @param name the listed name
     * @return the engine kind, or {@code null} if the name is qualified or names no engine kind
     */
    private static @Nullable AnimationKind findEngineKind(@NotNull String name) {
        for (AnimationKind kind : AnimationKind.getEngineKinds()) {
            if (kind.getId().getName().equals(name)) {
                return kind;
            }
        }

        return null;
    }


    private final @NotNull PackContentReader content;
    private final @NotNull PackAssets pack;
    private final @NotNull Map<@NotNull String, @NotNull PackInstructionType> instructionTypes;

    /**
     * Creates a {@link PackAnimationReader} instance.
     *
     * @param content          the content reader, which resolves the declared names and the content ids of the instructions
     * @param pack             the pack whose sprite sheets hold the animations
     * @param instructionTypes the instruction types by keyword
     */
    PackAnimationReader(@NotNull PackContentReader content, @NotNull PackAssets pack,
                        @NotNull Map<@NotNull String, @NotNull PackInstructionType> instructionTypes) {
        this.content          = content;
        this.pack             = pack;
        this.instructionTypes = instructionTypes;
    }

    /**
     * Reads the library of a content file.
     *
     * @param file the content file
     * @return the library
     * @throws IOException if a section, a sprite sheet definition or an animation is invalid
     */
    @NotNull AnimationLibrary read(@NotNull JsonObjectReader file) throws IOException {
        List<AnimationKind> kinds = this.readKinds(file);
        List<AnimationProgram> programs = new ArrayList<>();
        List<AnimationSet> sets = new ArrayList<>();
        String section = AnimationSet.KIND.getName();

        if (!file.has(section)) {
            return new AnimationLibrary(kinds, programs, sets);
        }

        Map<String, AnimationKind> kindsByName = new LinkedHashMap<>();

        for (AnimationKind kind : AnimationKind.getEngineKinds()) {
            kindsByName.put(kind.getId().getName(), kind);
        }

        for (AnimationKind kind : kinds) {
            kindsByName.put(kind.getId().getName(), kind);
        }

        JsonObjectReader objects = file.get(section) instanceof List<?> ? null : file.getObject(section);
        List<String> names = PackContentReader.getDeclaredNames(file, section);

        for (String name : names) {
            String location = objects != null ? objects.getLocation(name) : file.getLocation(section);
            ContentId id = this.content.declareId(name, location);
            ResourceKey sheet = this.readSpriteSheetKey(objects, name, location);
            AnimationSet.Builder set = new AnimationSet.Builder(id);
            String definitionPath = this.pack.findPath(ResourceTypes.SPRITE_SHEET, sheet);

            if (definitionPath == null) {
                throw Exceptions.newIOException("{0}: the pack has no sprite sheet {1}.", location, sheet);
            }

            JsonObjectReader definition = JsonObjectReader.parse(this.pack.getSource().read(definitionPath), definitionPath);

            if (definition.has(ANIMATIONS_FIELD)) {
                programs.add(this.readProgram(definition, id, kindsByName, set));
            }

            sets.add(set.build());
        }

        try {
            return new AnimationLibrary(kinds, programs, sets);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: {1}", file.getLocation(section), exception.getMessage());
        }
    }

    private @NotNull List<@NotNull AnimationKind> readKinds(@NotNull JsonObjectReader file) throws IOException {
        String section = AnimationKind.KIND.getName();
        List<String> names = file.has(section) ? file.getTextList(section) : List.of();
        List<AnimationKind> kinds = new ArrayList<>(names.size());

        for (int index = 0; index < names.size(); index++) {
            String name = names.get(index);
            String location = JsonObjectReader.getElementLocation(file.getLocation(section), index);
            AnimationKind kind = findEngineKind(name);

            try {
                kind = kind != null ? kind : new AnimationKind(ContentId.parse(name, this.content.getNamespace()));
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "{0}: invalid animation kind {1}.", location, name);
            }

            if (names.indexOf(name) != index) {
                throw Exceptions.newIOException("{0}: the animation kind {1} is listed twice.", location, name);
            }

            kinds.add(kind);
        }

        return List.copyOf(kinds);
    }

    private @NotNull ResourceKey readSpriteSheetKey(@Nullable JsonObjectReader objects, @NotNull String name, @NotNull String location) throws IOException {
        if (objects == null) {
            return this.createKey(name, location);
        }

        JsonObjectReader set = objects.getObject(name);

        for (Object field : set.getNames()) {
            if (!SPRITE_SHEET_FIELD.equals(field)) {
                throw Exceptions.newIOException("{0}: unknown field.", set.getLocation(String.valueOf(field)));
            }
        }

        String sheet = set.findText(SPRITE_SHEET_FIELD);

        return this.createKey(sheet != null ? sheet : name, location);
    }

    private @NotNull ResourceKey createKey(@NotNull String name, @NotNull String location) throws IOException {
        try {
            return ResourceKey.of(name);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid sprite sheet id {1}.", location, name);
        }
    }

    private @NotNull AnimationProgram readProgram(@NotNull JsonObjectReader definition, @NotNull ContentId id,
                                                  @NotNull Map<@NotNull String, @NotNull AnimationKind> kinds,
                                                  @NotNull AnimationSet.Builder set) throws IOException {
        JsonObjectReader animations = definition.getObject(ANIMATIONS_FIELD);
        int frameLimit = definition.getInt(COLUMNS_FIELD);
        Map<String, Integer> labels = new LinkedHashMap<>();
        int length = 0;

        for (Object name : animations.getNames()) {
            String animationName = String.valueOf(name);
            List<?> elements = animations.getArray(animationName);

            if (elements.isEmpty()) {
                throw Exceptions.newIOException("{0}: the animation {1} is empty.", animations.getLocation(animationName), animationName);
            }

            this.addLabel(labels, animationName, length, animations.getLocation(animationName));

            for (int index = 0; index < elements.size(); index++) {
                JsonObjectReader element = JsonObjectReader.of(elements.get(index), animations.getLocation(animationName) + "[" + index + "]");
                String label = this.findInlineLabel(element);

                if (label != null) {
                    this.addLabel(labels, label, length, element.getLocation());
                } else {
                    length++;
                }
            }
        }

        if (length == 0) {
            throw Exceptions.newIOException("{0}: the animation set {1} has animations without instructions.", animations.getLocation(), id);
        }

        List<AnimationInstruction> instructions = new ArrayList<>(length);

        for (Object name : animations.getNames()) {
            String animationName = String.valueOf(name);
            List<?> elements = animations.getArray(animationName);

            for (int index = 0; index < elements.size(); index++) {
                JsonObjectReader element = JsonObjectReader.of(elements.get(index), animations.getLocation(animationName) + "[" + index + "]");

                if (this.findInlineLabel(element) == null) {
                    instructions.add(this.readInstruction(element, labels, frameLimit));
                }
            }
        }

        List<AnimationLabel> programLabels = new ArrayList<>(labels.size());

        for (Map.Entry<String, Integer> label : labels.entrySet()) {
            if (label.getValue() >= length) {
                throw Exceptions.newIOException("{0}: the label {1} is after the last instruction.", animations.getLocation(), label.getKey());
            }

            programLabels.add(new AnimationLabel(label.getKey(), label.getValue()));
        }

        AnimationProgram program = new AnimationProgram(id, instructions, programLabels);

        for (Map.Entry<String, AnimationKind> kind : kinds.entrySet()) {
            Integer start = labels.get(kind.getKey());

            if (start != null && animations.has(kind.getKey())) {
                set.setAnimation(kind.getValue(), program, start);
            }
        }

        return program;
    }

    private void addLabel(@NotNull Map<@NotNull String, @NotNull Integer> labels, @NotNull String label, int position, @NotNull String location) throws IOException {
        if (label.isEmpty() || labels.putIfAbsent(label, position) != null) {
            throw Exceptions.newIOException("{0}: the label {1} is empty or defined twice.", location, label);
        }
    }

    private @Nullable String findInlineLabel(@NotNull JsonObjectReader element) throws IOException {
        if (!element.has(LABEL_FIELD)) {
            return null;
        }

        if (element.getNames().size() != 1) {
            throw Exceptions.newIOException("{0}: a label object holds only the label.", element.getLocation());
        }

        return element.getText(LABEL_FIELD);
    }

    private @NotNull AnimationInstruction readInstruction(@NotNull JsonObjectReader element, @NotNull Map<@NotNull String, @NotNull Integer> labels,
                                                          int frameLimit) throws IOException {
        PackInstructionType type = null;

        for (Object name : element.getNames()) {
            PackInstructionType named = this.instructionTypes.get(String.valueOf(name));

            if (named != null) {
                if (type != null) {
                    throw Exceptions.newIOException("{0}: an instruction has one keyword, found {1} and {2}.", element.getLocation(), type.getKeyword(),
                                                    named.getKeyword());
                }

                type = named;
            }
        }

        if (type == null) {
            throw Exceptions.newIOException("{0}: no instruction keyword in {1}.", element.getLocation(), element.getNames());
        }

        PackInstructionReader reader = new PackInstructionReader(element, type.getKeyword(), labels, this.content, frameLimit);

        return type.read(reader);
    }
}

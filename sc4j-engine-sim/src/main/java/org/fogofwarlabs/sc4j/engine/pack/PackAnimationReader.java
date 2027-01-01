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
 * sets of its {@code animationSets} section, each set with the JSON animations of its sprite sheet ({@code "spriteSheet"}, by default the
 * sheet of its own name) or of its own sprite sheets ({@code "spriteSheets"}).
 * <p>
 * The animations of a sheet are one program: the sheet's animations in file order, each a label at its first instruction. The program of a
 * set with one sheet has the id of the set, its frames are drawn from the sheet of the visual; the program of the sheet at index {@code n} of a
 * set with own sheets has the id of the set followed by {@code /n}, its clips draw their frames from that sheet with the sheet's
 * {@code rows} as facing rows ({@link AnimationClip#findSheet()}). An animation named by a kind of the file or an engine kind
 * ({@link AnimationKind#getEngineKinds()}) is that kind's animation of the set, once per set; others are blocks to jump to or call. An object
 * {@code {"label": name}} labels the next instruction. Labels are resolved in a first pass, so an instruction may name a later label; content
 * ids resolve through the content reader.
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
     * The field of an animation set that lists its own sprite sheets.
     */
    private static final @NotNull String SPRITE_SHEETS_FIELD = "spriteSheets";
    /**
     * The field of the frame columns of a sprite sheet definition, the number of frames of its animations.
     */
    private static final @NotNull String COLUMNS_FIELD = "columns";
    /**
     * The field of the frame rows of a sprite sheet definition, the facing rows of its clips.
     */
    private static final @NotNull String ROWS_FIELD = "rows";
    /**
     * The separator of a set id and the sheet index in the id of the program of an own sheet.
     */
    private static final char PROGRAM_SEPARATOR = '/';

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
     * @param content          the content reader that resolves declared names and content ids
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
            JsonObjectReader object = objects != null ? objects.getObject(name) : null;
            AnimationSet.Builder set = new AnimationSet.Builder(id);

            if (object != null && object.has(SPRITE_SHEETS_FIELD)) {
                List<String> sheets = object.getTextList(SPRITE_SHEETS_FIELD);

                this.checkFields(object, SPRITE_SHEETS_FIELD);

                for (int index = 0; index < sheets.size(); index++) {
                    String sheetLocation = JsonObjectReader.getElementLocation(object.getLocation(SPRITE_SHEETS_FIELD), index);
                    ResourceKey sheet = this.createKey(sheets.get(index), sheetLocation);
                    JsonObjectReader definition = this.readDefinition(sheet, sheetLocation);
                    ContentId programId = ContentId.of(id.getNamespace(), id.getName() + PROGRAM_SEPARATOR + index);

                    if (definition.has(ANIMATIONS_FIELD)) {
                        programs.add(this.readProgram(definition, programId, kindsByName, set, sheet));
                    }
                }
            } else {
                JsonObjectReader definition = this.readDefinition(this.readSpriteSheetKey(object, name, location), location);

                if (definition.has(ANIMATIONS_FIELD)) {
                    programs.add(this.readProgram(definition, id, kindsByName, set, null));
                }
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

    private @NotNull ResourceKey readSpriteSheetKey(@Nullable JsonObjectReader set, @NotNull String name, @NotNull String location) throws IOException {
        if (set == null) {
            return this.createKey(name, location);
        }

        this.checkFields(set, SPRITE_SHEET_FIELD);

        String sheet = set.findText(SPRITE_SHEET_FIELD);

        return this.createKey(sheet != null ? sheet : name, location);
    }

    private void checkFields(@NotNull JsonObjectReader set, @NotNull String allowedField) throws IOException {
        for (Object field : set.getNames()) {
            if (!allowedField.equals(field)) {
                throw Exceptions.newIOException("{0}: unknown field.", set.getLocation(String.valueOf(field)));
            }
        }
    }

    private @NotNull JsonObjectReader readDefinition(@NotNull ResourceKey sheet, @NotNull String location) throws IOException {
        String definitionPath = this.pack.findPath(ResourceTypes.SPRITE_SHEET, sheet);

        if (definitionPath == null) {
            throw Exceptions.newIOException("{0}: the pack has no sprite sheet {1}.", location, sheet);
        }

        return JsonObjectReader.parse(this.pack.getSource().read(definitionPath), definitionPath);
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
                                                  @NotNull AnimationSet.Builder set, @Nullable ResourceKey sheet) throws IOException {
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
        int facings = sheet != null ? definition.getInt(ROWS_FIELD) : 0;

        for (Map.Entry<String, AnimationKind> kind : kinds.entrySet()) {
            Integer start = labels.get(kind.getKey());

            if (start == null || !animations.has(kind.getKey())) {
                continue;
            }

            try {
                if (sheet != null) {
                    set.setAnimation(kind.getValue(), program, start, sheet, facings);
                } else {
                    set.setAnimation(kind.getValue(), program, start);
                }
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "{0}: {1}", animations.getLocation(kind.getKey()), exception.getMessage());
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
                    throw Exceptions.newIOException("{0}: an instruction has one keyword, found {1} and {2}.", element.getLocation(),
                                                    type.getKeyword(), named.getKeyword());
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

package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.JsonFieldReader;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Holds the definitions of a group of settings in form order and validates saved values against them. Schemas merge ({@link #merge}) as long
 * as no key and no shared name repeats.
 * <p>
 * Each entry has the common fields {@code key}, {@code type}, {@code label}, {@code description}, {@code required}, {@code default} and
 * {@code message}, and the fields of its type: {@code check.contains}, {@code check.containsAny}, {@code detect.uninstallEntries},
 * {@code detect.programFolders} and {@code shared} ({@code directory}), {@code extensions} ({@code file}), {@code options}, {@code optionLabels}
 * and {@code localeDefault} ({@code choice}), {@code min}, {@code max} and {@code valueLabels} ({@code integer}) and {@code pattern}
 * ({@code string}). The labels of options and values are localized texts by option or by number, which forms show in place of the option or
 * the number. A manifest declares
 * only the types of {@link SettingType#isManifestType}; a schema built in code ({@link #of}) may also hold enumerations, decimal numbers, key
 * bindings, lists, pairs of integers and pairs of decimal numbers. No two settings of one mod have the same {@code shared} name, and no setting
 * of the manifest has the key of an engine setting ({@link EngineSettings}).
 */
public final class SettingsSchema {
    /**
     * The schema without settings.
     */
    public static final @NotNull SettingsSchema EMPTY = new SettingsSchema(Map.of());

    private static final @NotNull Pattern KEY_PATTERN = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");
    private static final @NotNull Pattern SHARED_NAME_PATTERN = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    private static final @NotNull Pattern ENTRY_NAME_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9 ._()+-]*");
    private static final @NotNull String PARENT_DIRECTORY = "..";

    private static final @NotNull String KEY_FIELD = "key";
    private static final @NotNull String TYPE_FIELD = "type";
    private static final @NotNull String LABEL_FIELD = "label";
    private static final @NotNull String DESCRIPTION_FIELD = "description";
    private static final @NotNull String REQUIRED_FIELD = "required";
    private static final @NotNull String DEFAULT_FIELD = "default";
    private static final @NotNull String MESSAGE_FIELD = "message";
    private static final @NotNull String CHECK_FIELD = "check";
    private static final @NotNull String CONTAINS_FIELD = "contains";
    private static final @NotNull String CONTAINS_ANY_FIELD = "containsAny";
    private static final @NotNull String DETECT_FIELD = "detect";
    private static final @NotNull String UNINSTALL_ENTRIES_FIELD = "uninstallEntries";
    private static final @NotNull String PROGRAM_FOLDERS_FIELD = "programFolders";
    private static final @NotNull String SHARED_FIELD = "shared";
    private static final @NotNull String EXTENSIONS_FIELD = "extensions";
    private static final @NotNull String OPTIONS_FIELD = "options";
    private static final @NotNull String OPTION_LABELS_FIELD = "optionLabels";
    private static final @NotNull String LOCALE_DEFAULT_FIELD = "localeDefault";
    private static final @NotNull String MINIMUM_FIELD = "min";
    private static final @NotNull String MAXIMUM_FIELD = "max";
    private static final @NotNull String VALUE_LABELS_FIELD = "valueLabels";
    private static final @NotNull String PATTERN_FIELD = "pattern";

    /**
     * Creates a {@link SettingsSchema} instance from definitions.
     *
     * @param definitions the definitions in form order
     * @return the created {@link SettingsSchema} instance
     * @throws IllegalArgumentException if two definitions have the same key or the same shared name
     */
    public static @NotNull SettingsSchema of(@NotNull List<? extends @NotNull SettingDefinition<?>> definitions) {
        Map<String, SettingDefinition<?>> byKey = new LinkedHashMap<>();
        Set<String> sharedNames = new HashSet<>();

        for (SettingDefinition<?> definition : definitions) {
            String sharedName = definition.findSharedName();

            if (byKey.putIfAbsent(definition.getName(), definition) != null) {
                throw Exceptions.newIllegalArgumentException("Duplicate setting key: {0}", definition.getName());
            }

            if (sharedName != null && !sharedNames.add(sharedName)) {
                throw Exceptions.newIllegalArgumentException("Duplicate shared name: {0}", sharedName);
            }
        }

        return new SettingsSchema(byKey);
    }

    /**
     * Reads the manifest's {@code settings} list. Every problem is reported, a field that the entry's type does not know included; the schema
     * holds the entries without problems.
     *
     * @param settings the parsed list, or {@code null} when the manifest has no settings
     * @param path     the path of the list in the manifest, such as {@code settings}
     * @param problems receives the problems
     * @return the read schema
     */
    public static @NotNull SettingsSchema read(@Nullable List<?> settings, @NotNull String path, @NotNull ValidationResult.Builder problems) {
        if (settings == null) {
            return EMPTY;
        }

        Map<String, SettingDefinition<?>> byKey = new LinkedHashMap<>();
        Set<String> sharedNames = new HashSet<>();

        for (int index = 0; index < settings.size(); index++) {
            String entryPath = path + "[" + index + "]";
            JsonFieldReader entry = JsonFieldReader.of(settings.get(index), entryPath, problems);
            SettingDefinition<?> definition = entry == null ? null : readDefinition(entry);

            if (definition == null) {
                continue;
            }

            String sharedName = definition.findSharedName();

            if (byKey.putIfAbsent(definition.getName(), definition) != null) {
                problems.add(ProblemCode.SETTING_DUPLICATE, entry.getPath(KEY_FIELD),
                             "Another setting already has the key {0}.", definition.getName());
            }

            if (sharedName != null && !sharedNames.add(sharedName)) {
                problems.add(ProblemCode.SETTING_DUPLICATE, entry.getPath(SHARED_FIELD),
                             "Another setting already has the shared name {0}.", sharedName);
            }
        }

        return new SettingsSchema(byKey);
    }

    private static @Nullable SettingDefinition<?> readDefinition(@NotNull JsonFieldReader entry) {
        ValidationResult.Builder problems = entry.getProblems();
        String key = entry.readRequiredString(KEY_FIELD);
        String typeName = entry.readRequiredString(TYPE_FIELD);
        LocalizedText label = entry.readRequiredLocalizedText(LABEL_FIELD);
        LocalizedText description = entry.readOptionalLocalizedText(DESCRIPTION_FIELD);
        Boolean required = entry.readOptionalBoolean(REQUIRED_FIELD);
        LocalizedText message = entry.readOptionalLocalizedText(MESSAGE_FIELD);

        if (key != null && !KEY_PATTERN.matcher(key).matches()) {
            problems.add(ProblemCode.FIELD_VALUE, entry.getPath(KEY_FIELD),
                         "Invalid key {0}: expected a letter followed by letters, digits, _ or -.", key);
            key = null;
        }

        if (key != null && EngineSettings.isEngineSetting(key)) {
            problems.add(ProblemCode.SETTING_DUPLICATE, entry.getPath(KEY_FIELD), "The key {0} is the key of an engine setting.", key);
            key = null;
        }

        SettingType type = typeName == null ? null : SettingType.fromName(typeName);

        if (typeName != null && type == null) {
            problems.add(ProblemCode.SETTING_TYPE_UNKNOWN, entry.getPath(TYPE_FIELD), "Unknown setting type {0}.", typeName);
        } else if (type != null && !type.isManifestType()) {
            problems.add(ProblemCode.SETTING_TYPE_UNKNOWN, entry.getPath(TYPE_FIELD), "The setting type {0} is declared in code only.", typeName);
            type = null;
        }

        if (key == null || type == null || label == null) {
            return null;
        }

        boolean isRequired = required != null && required;
        SettingDefinition<?> definition = switch (type) {
            case DIRECTORY -> readDirectorySetting(entry, key, label, description, isRequired, message);
            case FILE -> new FileSetting(key, label, description, isRequired, null, message, readList(entry, EXTENSIONS_FIELD));
            case CHOICE -> readChoiceSetting(entry, key, label, description, isRequired, message);
            case BOOLEAN -> new BooleanSetting(key, label, description, isRequired, null, message);
            case INTEGER -> readIntegerSetting(entry, key, label, description, isRequired, message);
            case STRING -> readStringSetting(entry, key, label, description, isRequired, message);
            case ENUM, DECIMAL, KEY_BINDINGS, LIST, PAIR, DECIMAL_PAIR -> null;
        };

        if (definition == null) {
            return null;
        }

        SettingDefinition<?> withDefault = readDefault(entry, DEFAULT_FIELD, definition);

        entry.checkNoOtherFields();

        return withDefault;
    }

    /**
     * Reads the default of a setting: converts it with the setting and checks it, except for paths, which a default may name before they
     * exist.
     *
     * @param <T>        the Java type of the setting's value
     * @param entry      the JSON object that holds the default
     * @param field      the field of the default: {@code default} of the setting's own object, or the setting's key in an object of defaults
     * @param definition the setting
     * @return the setting with the default, the setting itself without the field, or {@code null} when the default is invalid
     */
    private static <T> @Nullable SettingDefinition<T> readDefault(@NotNull JsonFieldReader entry, @NotNull String field,
                                                                  @NotNull SettingDefinition<T> definition) {
        ValidationResult.Builder problems = entry.getProblems();
        Object savedDefault = entry.get(field);

        if (savedDefault == null) {
            return definition;
        }

        T defaultValue = definition.convert(savedDefault);

        if (defaultValue == null) {
            problems.add(ProblemCode.SETTING_INVALID, entry.getPath(field), "The default must be {0}.", definition.getType().getExpectation());

            return null;
        }

        SettingDefinition<T> withDefault = definition.withDefaultValue(defaultValue);
        SettingType type = definition.getType();

        if (type == SettingType.DIRECTORY || type == SettingType.FILE) {
            return withDefault;
        }

        ValidationResult.Builder defaultProblems = new ValidationResult.Builder();

        withDefault.check(defaultValue, defaultProblems);

        if (!defaultProblems.isValid()) {
            problems.add(ProblemCode.SETTING_INVALID, entry.getPath(field), "The default {0} fails the setting's own checks.", defaultValue);

            return null;
        }

        return withDefault;
    }

    /**
     * Reads the type fields of a {@code directory} setting ({@code check.contains}, {@code check.containsAny}, {@code detect} and
     * {@code shared}) and creates the setting. Every problem is reported.
     *
     * @param entry       the setting's JSON object
     * @param key         the setting key
     * @param label       the label
     * @param description the description, or {@code null}
     * @param required    whether a value must exist before the mod runs
     * @param message     the message of a failed check, or {@code null}
     * @return the created setting without a default, or {@code null} when a type field is invalid
     */
    private static @Nullable DirectorySetting readDirectorySetting(@NotNull JsonFieldReader entry, @NotNull String key, @NotNull LocalizedText label,
                                                                   @Nullable LocalizedText description, boolean required,
                                                                   @Nullable LocalizedText message) {
        ValidationResult.Builder problems = entry.getProblems();
        JsonFieldReader check = entry.readOptionalObject(CHECK_FIELD);
        JsonFieldReader detect = entry.readOptionalObject(DETECT_FIELD);
        List<String> containedPaths = check == null ? List.of() : readList(check, CONTAINS_FIELD);
        List<String> anyContainedPaths = check == null ? List.of() : readList(check, CONTAINS_ANY_FIELD);
        List<String> uninstallEntries = detect == null ? List.of() : readList(detect, UNINSTALL_ENTRIES_FIELD);
        List<String> programFolders = detect == null ? List.of() : readList(detect, PROGRAM_FOLDERS_FIELD);
        String sharedName = entry.readOptionalString(SHARED_FIELD);
        boolean valid = true;

        if (check != null) {
            check.checkNoOtherFields();
        }

        if (detect != null) {
            detect.checkNoOtherFields();
        }

        for (String containedPath : containedPaths) {
            if (!isRelativeInside(containedPath)) {
                problems.add(ProblemCode.SETTING_INVALID, entry.getPath(CHECK_FIELD) + "." + CONTAINS_FIELD,
                             "{0} is not a relative path inside the directory.", containedPath);
                valid = false;
            }
        }

        for (String anyContainedPath : anyContainedPaths) {
            if (!isRelativeInside(anyContainedPath)) {
                problems.add(ProblemCode.SETTING_INVALID, entry.getPath(CHECK_FIELD) + "." + CONTAINS_ANY_FIELD,
                             "{0} is not a relative path inside the directory.", anyContainedPath);
                valid = false;
            }
        }

        for (String uninstallEntry : uninstallEntries) {
            if (!ENTRY_NAME_PATTERN.matcher(uninstallEntry).matches()) {
                problems.add(ProblemCode.SETTING_INVALID, entry.getPath(DETECT_FIELD) + "." + UNINSTALL_ENTRIES_FIELD,
                             "Invalid uninstall entry name {0}: expected letters, digits, spaces and . _ ( ) + -.", uninstallEntry);
                valid = false;
            }
        }

        for (String programFolder : programFolders) {
            if (!isRelativeInside(programFolder)) {
                problems.add(ProblemCode.SETTING_INVALID, entry.getPath(DETECT_FIELD) + "." + PROGRAM_FOLDERS_FIELD,
                             "{0} is not a relative path inside a program folder.", programFolder);
                valid = false;
            }
        }

        if (sharedName != null && !SHARED_NAME_PATTERN.matcher(sharedName).matches()) {
            problems.add(ProblemCode.SETTING_INVALID, entry.getPath(SHARED_FIELD),
                         "Invalid shared name {0}: expected lower case letters and digits, separated by single hyphens.", sharedName);
            valid = false;
        }

        if (!valid) {
            return null;
        }

        return new DirectorySetting(key, label, description, required, null, message,
                                    containedPaths, anyContainedPaths, uninstallEntries, programFolders, sharedName);
    }

    private static @Nullable ChoiceSetting readChoiceSetting(@NotNull JsonFieldReader entry, @NotNull String key, @NotNull LocalizedText label,
                                                             @Nullable LocalizedText description, boolean required,
                                                             @Nullable LocalizedText message) {
        List<String> options = readList(entry, OPTIONS_FIELD);
        Map<String, LocalizedText> labels = readLabels(entry, OPTION_LABELS_FIELD);
        Boolean localeDefault = entry.readOptionalBoolean(LOCALE_DEFAULT_FIELD);

        if (options.isEmpty()) {
            entry.getProblems().add(ProblemCode.FIELD_MISSING, entry.getPath(OPTIONS_FIELD), "A choice setting needs at least one option.");

            return null;
        }

        if (labels == null) {
            return null;
        }

        for (String option : labels.keySet()) {
            if (!options.contains(option)) {
                entry.getProblems().add(ProblemCode.SETTING_INVALID, entry.getPath(OPTION_LABELS_FIELD) + '.' + option,
                                        "{0} is not an option.", option);

                return null;
            }
        }

        return new ChoiceSetting(key, label, description, required, null, message, options, localeDefault != null && localeDefault)
                .withOptionLabels(labels);
    }

    private static @Nullable IntegerSetting readIntegerSetting(@NotNull JsonFieldReader entry, @NotNull String key, @NotNull LocalizedText label,
                                                               @Nullable LocalizedText description, boolean required,
                                                               @Nullable LocalizedText message) {
        Integer minimum = readBound(entry, MINIMUM_FIELD);
        Integer maximum = readBound(entry, MAXIMUM_FIELD);
        Map<String, LocalizedText> labels = readLabels(entry, VALUE_LABELS_FIELD);
        Map<Integer, LocalizedText> valueLabels = new HashMap<>();

        if (minimum != null && maximum != null && minimum > maximum) {
            entry.getProblems().add(ProblemCode.SETTING_INVALID, entry.getPath(MINIMUM_FIELD), "min {0} is above max {1}.", minimum, maximum);

            return null;
        }

        if (labels == null) {
            return null;
        }

        for (Map.Entry<String, LocalizedText> labelled : labels.entrySet()) {
            Integer value = parseInteger(labelled.getKey());

            if (value == null || (minimum != null && value < minimum) || (maximum != null && value > maximum)) {
                entry.getProblems().add(ProblemCode.SETTING_INVALID, entry.getPath(VALUE_LABELS_FIELD) + '.' + labelled.getKey(),
                                        "{0} is not a whole number in the range.", labelled.getKey());

                return null;
            }

            valueLabels.put(value, labelled.getValue());
        }

        return new IntegerSetting(key, label, description, required, null, message, minimum, maximum).withValueLabels(valueLabels);
    }

    private static @Nullable StringSetting readStringSetting(@NotNull JsonFieldReader entry, @NotNull String key, @NotNull LocalizedText label,
                                                             @Nullable LocalizedText description, boolean required,
                                                             @Nullable LocalizedText message) {
        String expression = entry.readOptionalString(PATTERN_FIELD);
        Pattern pattern;

        try {
            pattern = expression == null ? null : Pattern.compile(expression);
        } catch (PatternSyntaxException exception) {
            entry.getProblems().add(ProblemCode.SETTING_INVALID, entry.getPath(PATTERN_FIELD),
                                    "Invalid regular expression: {0}", exception.getDescription());

            return null;
        }

        return new StringSetting(key, label, description, required, null, message, pattern);
    }

    /**
     * Reads an optional list of strings.
     *
     * @param entry the JSON object
     * @param name  the field name
     * @return the strings, empty when the field is missing or invalid
     */
    private static @NotNull List<@NotNull String> readList(@NotNull JsonFieldReader entry, @NotNull String name) {
        List<String> values = entry.readOptionalStringList(name);

        return values == null ? List.of() : values;
    }

    /**
     * Reads an optional object of labels: a localized text by the option or the number it labels.
     *
     * @param entry the JSON object
     * @param name  the field name
     * @return the labels by name, empty when the field is missing, or {@code null} after a problem
     */
    private static @Nullable Map<@NotNull String, @NotNull LocalizedText> readLabels(@NotNull JsonFieldReader entry, @NotNull String name) {
        JsonFieldReader object = entry.readOptionalObject(name);
        Map<String, LocalizedText> labels = new LinkedHashMap<>();

        if (object == null) {
            return entry.has(name) ? null : labels;
        }

        for (String labelled : object.getNames()) {
            LocalizedText label = object.readRequiredLocalizedText(labelled);

            if (label == null) {
                return null;
            }

            labels.put(labelled, label);
        }

        return labels;
    }

    private static @Nullable Integer parseInteger(@NotNull String text) {
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static @Nullable Integer readBound(@NotNull JsonFieldReader entry, @NotNull String name) {
        Long bound = entry.readOptionalInteger(name);

        if (bound == null) {
            return null;
        }

        if (bound < Integer.MIN_VALUE || bound > Integer.MAX_VALUE) {
            entry.getProblems().add(ProblemCode.SETTING_INVALID, entry.getPath(name), "{0} is not a 32-bit integer.", bound);

            return null;
        }

        return bound.intValue();
    }

    /**
     * Checks whether a path names a file or folder inside a folder.
     *
     * @param path the path, with {@code /} separators
     * @return {@code true} if the path is relative, not empty and does not leave the folder, {@code false} otherwise
     */
    private static boolean isRelativeInside(@NotNull String path) {
        try {
            Path relative = Path.of(path);

            return !relative.isAbsolute() && relative.getRoot() == null && !relative.normalize().startsWith(PARENT_DIRECTORY) &&
                   !relative.normalize().toString().isEmpty();
        } catch (InvalidPathException exception) {
            return false;
        }
    }


    private final @NotNull List<@NotNull SettingDefinition<?>> definitions;
    private final @NotNull Map<@NotNull String, @NotNull SettingDefinition<?>> definitionsByKey;

    /**
     * Creates a {@link SettingsSchema} instance.
     *
     * @param definitionsByKey the definitions by key, in form order
     */
    private SettingsSchema(@NotNull Map<@NotNull String, @NotNull SettingDefinition<?>> definitionsByKey) {
        this.definitions      = List.copyOf(definitionsByKey.values());
        this.definitionsByKey = Map.copyOf(definitionsByKey);
    }

    /**
     * @return the definitions in form order
     */
    public @NotNull List<@NotNull SettingDefinition<?>> getDefinitions() {
        return this.definitions;
    }

    /**
     * Finds the definition of a setting by name.
     *
     * @param name the setting's name
     * @return the definition, or {@code null} when the schema has no setting of the name
     */
    public @Nullable SettingDefinition<?> findDefinition(@NotNull String name) {
        return this.definitionsByKey.get(name);
    }

    /**
     * Finds the definition of a typed key.
     *
     * @param <T> the Java type of the setting's value
     * @param key the key
     * @return the definition, or {@code null} when the schema has no setting of the key's name and value type
     */
    @SuppressWarnings("unchecked")
    public <T> @Nullable SettingDefinition<T> findDefinition(@NotNull SettingKey<T> key) {
        SettingDefinition<?> definition = this.definitionsByKey.get(key.getName());

        return definition != null && definition.getKey().equals(key) ? (SettingDefinition<T>) definition : null;
    }

    /**
     * Merges this schema with another: this schema's definitions first, then the other's.
     *
     * @param other the other schema
     * @return the created {@link SettingsSchema} instance
     * @throws IllegalArgumentException if a key or a shared name is in both schemas
     */
    public @NotNull SettingsSchema merge(@NotNull SettingsSchema other) {
        List<SettingDefinition<?>> merged = new ArrayList<>(this.definitions);

        merged.addAll(other.definitions);

        return of(merged);
    }

    /**
     * Reads the defaults a manifest gives the settings of this schema, such as {@code engineDefaults}: an object of setting keys and default
     * values in the settings value file's form. Each default is converted with its setting and must pass the setting's checks; a path default
     * of a {@code directory} or {@code file} setting is not checked, as it may name a path that does not exist yet. Every problem is reported;
     * a setting keeps its own default where the object gives none or an invalid one.
     *
     * @param defaults the object of defaults by setting key, or {@code null} when the manifest gives none
     * @return the schema with the read defaults, in the same order
     */
    public @NotNull SettingsSchema readDefaults(@Nullable JsonFieldReader defaults) {
        if (defaults == null) {
            return this;
        }

        Map<String, SettingDefinition<?>> byKey = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : this.definitions) {
            byKey.put(definition.getName(), definition);
        }

        for (String name : defaults.getNames()) {
            SettingDefinition<?> definition = this.definitionsByKey.get(name);
            SettingDefinition<?> withDefault = definition == null ? null : readDefault(defaults, name, definition);

            if (definition == null) {
                defaults.getProblems().add(ProblemCode.SETTING_INVALID, defaults.getPath(name), "There is no setting {0}.", name);
            } else if (withDefault != null) {
                byKey.put(name, withDefault);
            }
        }

        return new SettingsSchema(byKey);
    }

    /**
     * Resolves the schema for a user's locale: each {@code choice} setting whose default follows the user's locale
     * ({@link ChoiceSetting#isLocaleDefault}) takes the locale's option as its default ({@link ChoiceSetting#withLocale}); the other settings
     * stay.
     *
     * @param locale the user's locale
     * @return the schema resolved for the locale, in the same order
     */
    public @NotNull SettingsSchema withLocale(@NotNull Locale locale) {
        Map<String, SettingDefinition<?>> byKey = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : this.definitions) {
            SettingDefinition<?> resolved = definition;

            if (definition instanceof ChoiceSetting choice && choice.isLocaleDefault()) {
                resolved = choice.withLocale(locale);
            }

            byKey.put(definition.getName(), resolved);
        }

        return new SettingsSchema(byKey);
    }

    /**
     * Creates the schema whose {@code directory} and {@code file} settings also look at the file system when they check a value, except at a
     * network share. A run checks without it: it opens the place with the permission of the user.
     *
     * @return the schema with the same settings in the same order
     */
    @ClosedToMods("Looks at the disk without a permission. Open the place.")
    public @NotNull SettingsSchema withPlaceChecks() {
        Map<String, SettingDefinition<?>> byKey = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : this.definitions) {
            byKey.put(definition.getName(), definition.withPlaceChecks());
        }

        return new SettingsSchema(byKey);
    }

    /**
     * Validates saved values: every required setting has a value or a default, and every value has its type and passes its checks. Saved values
     * without a setting are ignored.
     *
     * @param savedValues the parsed values by key, as the settings value file holds them
     * @return the problems, keyed by setting
     */
    public @NotNull ValidationResult validate(@NotNull Map<@NotNull String, ?> savedValues) {
        ValidationResult.Builder problems = new ValidationResult.Builder();

        for (SettingDefinition<?> definition : this.definitions) {
            definition.validate(savedValues.get(definition.getName()), problems);
        }

        return problems.build();
    }
}

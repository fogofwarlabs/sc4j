package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Defines one setting of a {@link SettingsSchema}: the attributes every type shares ({@code key}, {@code label}, {@code description},
 * {@code required}, {@code default} and the localized {@code message} of a failed check) and, in each subclass, the conversion between a JSON
 * value and the Java value of the type and the type's declarative checks. Types a manifest cannot declare ({@link SettingType#isManifestType})
 * are built in code.
 * <p>
 * Checks are declarative only: they look at the value and, for the paths of a schema with place checks
 * ({@link SettingsSchema#withPlaceChecks}), at the file system; they never run mod code. A problem of a value is shown in a language with the
 * setting's label and what its checks expect ({@link #describeProblem}), the same in every form.
 *
 * @param <T> the Java type of the setting's value
 */
public abstract sealed class SettingDefinition<T> permits DirectorySetting, FileSetting, ChoiceSetting, BooleanSetting, IntegerSetting, StringSetting,
                                                          EnumSetting, DecimalSetting, KeyBindingSetting, ListSetting, PairSetting,
                                                          DecimalPairSetting {
    /**
     * Separates the items of a list in a described expectation.
     */
    static final @NotNull String LIST_SEPARATOR = ", ";

    private static final @NotNull String RANGE_SEPARATOR = " .. ";

    /**
     * Describes a range of values as its bounds around a separator, such as {@code 0 .. 100}; a missing bound stays empty.
     *
     * @param minimum the smallest allowed value, or {@code null} for no lower bound
     * @param maximum the largest allowed value, or {@code null} for no upper bound
     * @return the described range
     */
    static @NotNull String describeRange(@Nullable Object minimum, @Nullable Object maximum) {
        return (minimum == null ? "" : minimum.toString()) + RANGE_SEPARATOR + (maximum == null ? "" : maximum.toString());
    }

    /**
     * Converts a JSON value to the text of a path: a string that is not blank and a valid path.
     *
     * @param json the parsed JSON value
     * @return the text, or {@code null} if the value is not a valid path string
     */
    static @Nullable String convertPath(@NotNull Object json) {
        if (!(json instanceof String text) || text.isBlank()) {
            return null;
        }

        try {
            Path.of(text);
        } catch (InvalidPathException exception) {
            return null;
        }

        return text;
    }


    private final @NotNull SettingKey<T> key;

    private final @NotNull LocalizedText label;
    private final @Nullable LocalizedText description;

    private final boolean required;
    private final @Nullable T defaultValue;
    private final @Nullable LocalizedText message;

    /**
     * Creates a {@link SettingDefinition} instance.
     *
     * @param key          the key of the setting, with the Java type of its value
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     */
    SettingDefinition(@NotNull SettingKey<T> key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                      boolean required, @Nullable T defaultValue, @Nullable LocalizedText message) {
        this.key = key;

        this.label       = label;
        this.description = description;

        this.required     = required;
        this.defaultValue = defaultValue;
        this.message      = message;
    }

    /**
     * @return the type of the setting
     */
    public abstract @NotNull SettingType getType();

    /**
     * @return the key of the setting, with the Java type of its value
     */
    public @NotNull SettingKey<T> getKey() {
        return this.key;
    }

    /**
     * @return the name of the setting, its key in the manifest and in the settings value file
     */
    public @NotNull String getName() {
        return this.key.getName();
    }

    /**
     * @return the label of the form field
     */
    public @NotNull LocalizedText getLabel() {
        return this.label;
    }

    /**
     * @return the longer description, or {@code null} when there is none
     */
    public @Nullable LocalizedText findDescription() {
        return this.description;
    }

    /**
     * @return {@code true} if a value or a default must exist before the mod runs, {@code false} otherwise
     */
    public boolean isRequired() {
        return this.required;
    }

    /**
     * @return the value used when none is saved, or {@code null}
     */
    public @Nullable T findDefaultValue() {
        return this.defaultValue;
    }

    /**
     * @return the localized message shown when a check fails, or {@code null} for the generic message
     */
    public @Nullable LocalizedText findMessage() {
        return this.message;
    }

    /**
     * Returns the name under which mods share one value of the setting ({@code shared}); only a {@code directory} setting declares one.
     *
     * @return the shared name, or {@code null} when the value belongs to this mod only
     */
    public @Nullable String findSharedName() {
        return null;
    }


    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the value, or {@code null} if the JSON value is not a value of the type
     */
    public abstract @Nullable T convert(@NotNull Object json);

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: a string, a boolean, a {@link Long}, a {@link Double}, a {@link java.util.List} or a {@link java.util.Map}
     */
    public abstract @NotNull Object toJson(@NotNull T value);

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    public abstract void check(@NotNull T value, @NotNull ValidationResult.Builder problems);

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    abstract @NotNull SettingDefinition<T> withDefaultValue(@Nullable T defaultValue);

    /**
     * Creates the same setting whose checks also look at the file system, for a setting that holds paths.
     *
     * @return the created setting, or this one if it holds no path
     */
    @NotNull SettingDefinition<T> withPlaceChecks() {
        return this;
    }

    /**
     * Describes a problem of a value of this setting in a language: the setting's own {@code message} when the problem carries it, else the
     * message of the problem's code ({@link ProblemCode#getMessage()}) with the setting's label and what the setting's checks expect, such as
     * the options or the range.
     *
     * @param problem  the problem, found in a value of this setting
     * @param language the display language, such as {@code ko}
     * @return the message to show
     */
    public @NotNull String describeProblem(@NotNull ValidationProblem problem, @NotNull String language) {
        LocalizedText problemMessage = problem.findMessage();

        if (problemMessage != null) {
            return problemMessage.get(language);
        }

        return Exceptions.format(problem.getCode().getMessage().get(language), this.label.get(language),
                                 this.describeExpectation(problem.getCode(), language));
    }

    /**
     * Describes what the setting's checks expect, which the message of a problem names.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the expectation, empty for none
     */
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        return "";
    }

    /**
     * Casts a value of the setting's Java type.
     *
     * @param value the value
     * @return the value as the setting's Java type
     * @throws IllegalArgumentException if the value does not have the setting's Java type
     */
    public @NotNull T cast(@NotNull Object value) {
        Class<T> valueType = this.key.getValueType();

        if (!valueType.isInstance(value)) {
            throw Exceptions.newIllegalArgumentException("A value of the {0} setting {1} must be a {2}: {3}",
                                                         this.getType().getName(), this.getName(), valueType.getSimpleName(), value);
        }

        return valueType.cast(value);
    }

    /**
     * Returns the value of a saved JSON value, or the default if nothing is saved.
     *
     * @param saved the parsed JSON value from the settings value file, or {@code null} when none is saved
     * @return the value, or {@code null} when nothing is saved and there is no default, or the saved value has the wrong type
     */
    public @Nullable T resolve(@Nullable Object saved) {
        return saved == null ? this.findDefaultValue() : this.convert(saved);
    }

    /**
     * Validates a saved JSON value: a value must exist when the setting is required, it must have the type's JSON type and it must pass the
     * type's declarative checks. Without a saved value the default is checked.
     *
     * @param saved    the parsed JSON value from the settings value file, or {@code null} when none is saved
     * @param problems receives the problems
     */
    public final void validate(@Nullable Object saved, @NotNull ValidationResult.Builder problems) {
        T value = this.resolve(saved);

        if (value == null && saved != null) {
            problems.add(ProblemCode.VALUE_TYPE, this.getName(), "Expected {0}.", this.getType().getExpectation());

            return;
        }

        if (value == null) {
            if (this.required) {
                problems.add(ProblemCode.VALUE_REQUIRED, this.getName(), "A value is required.");
            }

            return;
        }

        this.check(value, problems);
    }
}

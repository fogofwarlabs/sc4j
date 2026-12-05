package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Defines one setting of a settings schema ({@link SettingsSchema}): the attributes every type shares ({@code key}, {@code label},
 * {@code description}, {@code required}, {@code default} and the localized {@code message} of a failed check) and, in each subclass, how a
 * JSON value converts to the Java value of the type and back and the declarative checks of the type. The manifest's pre-run settings, the
 * engine's settings ({@link EngineSettings}) and a mod's in-game options are made of them; the types a manifest cannot declare
 * ({@link SettingType#isManifestType}: enumerations, decimal numbers, key bindings, lists and pairs) let a mod keep its whole client settings in
 * an options schema built in code.
 * <p>
 * Checks are declarative only: they look at the value and, for paths, at the file system; they never run mod code.
 *
 * @param <T> the Java type of the setting's value
 */
public abstract sealed class SettingDefinition<T> permits DirectorySetting, FileSetting, ChoiceSetting, BooleanSetting, IntegerSetting, StringSetting,
                                                          EnumSetting, DecimalSetting, KeyBindingSetting, ListSetting, PairSetting,
                                                          DecimalPairSetting {
    /**
     * Converts a JSON value to a path: a string that is not blank and a valid path.
     *
     * @param json the parsed JSON value
     * @return the path, or {@code null} if the value is not a valid path string
     */
    static @Nullable Path convertPath(@NotNull Object json) {
        if (!(json instanceof String text) || text.isBlank()) {
            return null;
        }

        try {
            return Path.of(text);
        } catch (InvalidPathException exception) {
            return null;
        }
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
    public @Nullable LocalizedText getDescription() {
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
    public @Nullable T getDefaultValue() {
        return this.defaultValue;
    }

    /**
     * @return the localized message shown when a check fails, or {@code null} for the generic message
     */
    public @Nullable LocalizedText getMessage() {
        return this.message;
    }

    /**
     * Returns the name under which mods share one value of the setting ({@code shared}); only a {@code directory} setting declares one.
     *
     * @return the shared name, or {@code null} when the value belongs to this mod only
     */
    public @Nullable String getSharedName() {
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
     * @param problems receives a problem for each failed check, with this setting's {@link #getMessage() message}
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
     * Returns the value a saved JSON value stands for, the default when nothing is saved.
     *
     * @param saved the parsed JSON value from the settings value file, or {@code null} when none is saved
     * @return the value, or {@code null} when nothing is saved and there is no default, or the saved value has the wrong type
     */
    public @Nullable T resolve(@Nullable Object saved) {
        return saved == null ? this.getDefaultValue() : this.convert(saved);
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

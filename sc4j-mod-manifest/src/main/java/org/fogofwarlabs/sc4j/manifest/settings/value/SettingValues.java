package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the validated, typed values of a {@link SettingsSchema}: the saved values and the defaults of the settings without one. A value is read
 * and set by its {@link SettingKey}; a set value passes the setting's checks first and is reported to the listeners. {@link #toSavedValues}
 * returns the values in the settings value file's form, and {@link #getChangeCount} counts the changes. The values are not thread-safe.
 */
public final class SettingValues {
    /**
     * Receives the changes of setting values.
     */
    @FunctionalInterface
    public interface Listener {
        /**
         * Called after a setting's value changed.
         *
         * @param key the key of the setting
         */
        void onChanged(@NotNull SettingKey<?> key);
    }

    /**
     * Creates a {@link SettingValues} instance from saved values that pass the schema.
     *
     * @param schema      the settings schema
     * @param savedValues the parsed values by name, as the settings value file holds them
     * @return the created {@link SettingValues} instance
     * @throws SettingValuesException if a required value is missing, or a value has the wrong type or fails its checks
     */
    public static @NotNull SettingValues resolve(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, ?> savedValues) throws SettingValuesException {
        ValidationResult result = schema.validate(savedValues);

        if (!result.isValid()) {
            throw new SettingValuesException(result);
        }

        Map<String, Object> values = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            Object value = definition.resolve(savedValues.get(definition.getName()));

            if (value != null) {
                values.put(definition.getName(), value);
            }
        }

        return new SettingValues(schema, values);
    }

    /**
     * Creates a {@link SettingValues} instance from the saved values that can be used, each checked on its own: a value that has the wrong type or
     * fails its checks is reported. A setting without a usable saved value takes its default. A setting whose default is missing or fails its checks
     * has no value then ({@link #hasValue}), also when it is required.
     *
     * @param schema      the settings schema
     * @param savedValues the parsed values by name, as the settings value file holds them
     * @param problems    receives the problems of the saved values that were not used
     * @return the created {@link SettingValues} instance
     */
    public static @NotNull SettingValues resolve(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, ?> savedValues,
                                                 @NotNull ValidationResult.Builder problems) {
        Map<String, Object> values = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            Object savedValue = savedValues.get(definition.getName());
            Object value = savedValue == null ? null : resolveUsable(definition, savedValue, problems);

            if (value == null) {
                value = resolveUsable(definition, null, new ValidationResult.Builder());
            }

            if (value != null) {
                values.put(definition.getName(), value);
            }
        }

        return new SettingValues(schema, values);
    }

    /**
     * Resolves a saved value, or the default if nothing is saved, that passes the setting's checks.
     *
     * @param definition the setting
     * @param savedValue the parsed value, or {@code null} for the default
     * @param problems   receives the problems of the value
     * @return the typed value, or {@code null} if there is none or it fails the checks
     */
    private static @Nullable Object resolveUsable(@NotNull SettingDefinition<?> definition, @Nullable Object savedValue,
                                                  @NotNull ValidationResult.Builder problems) {
        ValidationResult.Builder valueProblems = new ValidationResult.Builder();

        definition.validate(savedValue, valueProblems);
        problems.addAll(valueProblems.build());

        return valueProblems.isValid() ? definition.resolve(savedValue) : null;
    }

    /**
     * Creates a {@link SettingValues} instance with the defaults of a schema.
     *
     * @param schema the settings schema
     * @return the created {@link SettingValues} instance
     * @throws SettingValuesException if a required setting has no default, or a default fails its checks
     */
    public static @NotNull SettingValues ofDefaults(@NotNull SettingsSchema schema) throws SettingValuesException {
        return resolve(schema, Map.of());
    }

    /**
     * Creates a {@link SettingValues} instance of the schema without settings ({@link SettingsSchema#EMPTY}).
     *
     * @return the created {@link SettingValues} instance
     */
    public static @NotNull SettingValues createEmpty() {
        return new SettingValues(SettingsSchema.EMPTY, new LinkedHashMap<>());
    }

    private static <T> @NotNull Object toJson(@NotNull SettingDefinition<T> definition, @NotNull Object value) {
        return definition.toJson(definition.cast(value));
    }


    private final @NotNull SettingsSchema schema;
    private final @NotNull Map<@NotNull String, @NotNull Object> values;

    private final @NotNull List<@NotNull Listener> listeners;

    private long changeCount;

    /**
     * Creates a {@link SettingValues} instance.
     *
     * @param schema the settings schema
     * @param values the typed values by name
     */
    private SettingValues(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, @NotNull Object> values) {
        this.schema = schema;
        this.values = values;

        this.listeners = new ArrayList<>();

        this.changeCount = 0;
    }

    /**
     * @return the settings schema the values belong to
     */
    public @NotNull SettingsSchema getSchema() {
        return this.schema;
    }

    /**
     * @return the number of value changes since creation
     */
    public long getChangeCount() {
        return this.changeCount;
    }

    /**
     * Checks whether a setting has a value, saved or default.
     *
     * @param key the key of the setting
     * @return {@code true} if the setting has a value, {@code false} otherwise
     * @throws IllegalArgumentException if the schema has no setting of the key
     */
    public boolean hasValue(@NotNull SettingKey<?> key) {
        this.requireDefinition(key);

        return this.values.containsKey(key.getName());
    }

    /**
     * Returns the value of a setting.
     *
     * @param <T> the Java type of the value
     * @param key the key of the setting
     * @return the value
     * @throws IllegalArgumentException if the schema has no setting of the key
     * @throws IllegalStateException    if the setting has no value
     */
    public <T> @NotNull T get(@NotNull SettingKey<T> key) {
        T value = this.find(key);

        if (value == null) {
            throw Exceptions.newIllegalStateException("The setting {0} has no value.", key);
        }

        return value;
    }

    /**
     * Returns the value of a setting that may have none.
     *
     * @param <T> the Java type of the value
     * @param key the key of the setting
     * @return the value, or {@code null} if the setting has none
     * @throws IllegalArgumentException if the schema has no setting of the key
     */
    public <T> @Nullable T find(@NotNull SettingKey<T> key) {
        SettingDefinition<T> definition = this.requireDefinition(key);
        Object value = this.values.get(key.getName());

        return value == null ? null : definition.cast(value);
    }

    /**
     * Sets the value of a setting after checking it, and notifies the listeners if the value changed.
     *
     * @param <T>   the Java type of the value
     * @param key   the key of the setting
     * @param value the value, or {@code null} to remove the value of a setting that is not required
     * @throws IllegalArgumentException if the schema has no setting of the key, the value fails the checks or is {@code null} for a required setting
     */
    public <T> void set(@NotNull SettingKey<T> key, @Nullable T value) {
        SettingDefinition<T> definition = this.requireDefinition(key);

        if (value == null && definition.isRequired()) {
            throw Exceptions.newIllegalArgumentException("The setting {0} needs a value.", key);
        }

        if (value != null) {
            ValidationResult.Builder problems = new ValidationResult.Builder();

            definition.check(definition.cast(value), problems);

            if (!problems.isValid()) {
                throw Exceptions.newIllegalArgumentException("Invalid value {0} of the setting {1}: {2}",
                                                             value, key, problems.build().getProblems().getFirst().describe());
            }
        }

        Object previous = value == null ? this.values.remove(key.getName()) : this.values.put(key.getName(), value);

        if (previous == null ? value == null : previous.equals(value)) {
            return;
        }

        this.changeCount++;

        for (Listener listener : List.copyOf(this.listeners)) {
            listener.onChanged(key);
        }
    }

    /**
     * Adds a listener of the changes.
     *
     * @param listener the listener
     */
    public void addListener(@NotNull Listener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener of the changes.
     *
     * @param listener the listener
     */
    public void removeListener(@NotNull Listener listener) {
        this.listeners.remove(listener);
    }

    /**
     * Returns the values in the settings value file's form ({@link SettingValuesFile#write}). A value equal to its setting's default is left
     * out, except for a shared setting ({@link SettingDefinition#findSharedName}).
     *
     * @return the JSON values by name, in schema order
     */
    public @NotNull Map<@NotNull String, @NotNull Object> toSavedValues() {
        Map<String, Object> savedValues = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : this.schema.getDefinitions()) {
            Object value = this.values.get(definition.getName());

            if (value != null && (definition.findSharedName() != null || !value.equals(definition.findDefaultValue()))) {
                savedValues.put(definition.getName(), toJson(definition, value));
            }
        }

        return savedValues;
    }

    private <T> @NotNull SettingDefinition<T> requireDefinition(@NotNull SettingKey<T> key) {
        SettingDefinition<T> definition = this.schema.findDefinition(key);

        if (definition == null) {
            throw Exceptions.newIllegalArgumentException("There is no {0} setting {1}.", key.getValueType().getSimpleName(), key);
        }

        return definition;
    }
}

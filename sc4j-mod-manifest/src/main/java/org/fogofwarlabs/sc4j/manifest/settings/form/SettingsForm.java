package org.fogofwarlabs.sc4j.manifest.settings.form;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingType;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Holds a settings form generated from a settings schema: one {@link FormField} per setting, in schema order. A form is filled from saved values
 * ({@link #create(SettingsSchema, Map)}) or typed values ({@link #create(SettingValues)}) and is saved ({@link #save}) or applied
 * ({@link #applyTo}). The forms of several mods can share one field per shared setting name.
 * <p>
 * Validation covers the declarative checks of the settings only. A required setting without a value or a value that fails its checks makes the
 * form invalid ({@link #isValid()}).
 */
public final class SettingsForm {
    /**
     * Creates a {@link SettingsForm} instance for a schema and the saved values, with fields of its own for the shared settings.
     *
     * @param schema      the settings schema
     * @param savedValues the saved values by key ({@link SettingValueStore#read()})
     * @return the created {@link SettingsForm} instance, every field validated
     */
    public static @NotNull SettingsForm create(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, ?> savedValues) {
        return create(schema, savedValues, new HashMap<>());
    }

    /**
     * Creates a {@link SettingsForm} instance for a schema and the saved values. A shared setting uses the field of its shared name if
     * {@code sharedFields} holds one; otherwise its created field is added under that name.
     *
     * @param schema       the settings schema
     * @param savedValues  the saved values by key ({@link SettingValueStore#read()})
     * @param sharedFields the fields of the shared settings by shared name; receives the created ones
     * @return the created {@link SettingsForm} instance, every field validated
     */
    public static @NotNull SettingsForm create(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, ?> savedValues,
                                               @NotNull Map<@NotNull String, @NotNull FormField> sharedFields) {
        Map<String, FormField> fields = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            String sharedName = definition.findSharedName();
            FormField field = sharedName == null ? null : sharedFields.get(sharedName);

            if (field == null) {
                Object saved = savedValues.get(definition.getName());

                field = new FormField(definition, saved != null ? saved : findDefaultValue(definition));
            }

            if (sharedName != null) {
                sharedFields.putIfAbsent(sharedName, field);
            }

            fields.put(definition.getName(), field);
        }

        return new SettingsForm(schema, fields);
    }

    /**
     * Creates a {@link SettingsForm} instance for typed values: every field holds the current value of its setting.
     *
     * @param values the values, whose schema gives the fields
     * @return the created {@link SettingsForm} instance, every field validated
     */
    public static @NotNull SettingsForm create(@NotNull SettingValues values) {
        Map<String, FormField> fields = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : values.getSchema().getDefinitions()) {
            fields.put(definition.getName(), new FormField(definition, readValue(values, definition)));
        }

        return new SettingsForm(values.getSchema(), fields);
    }

    /**
     * Creates a {@link SettingsForm} instance for some settings of typed values: every field holds the current value of its setting, and
     * applying the form sets these settings only.
     *
     * @param values the values
     * @param keys   the keys of the settings the form holds, in the order of the fields
     * @return the created {@link SettingsForm} instance, every field validated
     * @throws IllegalArgumentException if the values' schema has no setting of a key, or a key repeats
     */
    public static @NotNull SettingsForm create(@NotNull SettingValues values, @NotNull List<@NotNull SettingKey<?>> keys) {
        List<SettingDefinition<?>> definitions = new ArrayList<>(keys.size());
        Map<String, FormField> fields = new LinkedHashMap<>();

        for (SettingKey<?> key : keys) {
            SettingDefinition<?> definition = values.getSchema().findDefinition(key);

            if (definition == null) {
                throw Exceptions.newIllegalArgumentException("There is no {0} setting {1}.", key.getValueType().getSimpleName(), key);
            }

            definitions.add(definition);
            fields.put(definition.getName(), new FormField(definition, readValue(values, definition)));
        }

        return new SettingsForm(SettingsSchema.of(definitions), fields);
    }

    private static <T> @Nullable Object readValue(@NotNull SettingValues values, @NotNull SettingDefinition<T> definition) {
        T value = values.find(definition.getKey());

        return value != null ? definition.toJson(value) : findDefaultValue(definition);
    }

    /**
     * Returns the value a field starts with if nothing is saved: the setting's default, or {@code false} for a {@code boolean} setting without
     * a default.
     *
     * @param definition the setting
     * @return the value in the settings value file's form, or {@code null} for an empty field
     */
    private static <T> @Nullable Object findDefaultValue(@NotNull SettingDefinition<T> definition) {
        T defaultValue = definition.findDefaultValue();

        if (defaultValue == null) {
            return definition.getType() == SettingType.BOOLEAN ? Boolean.FALSE : null;
        }

        return definition.toJson(defaultValue);
    }

    private static <T> void applyValue(@NotNull SettingValues values, @NotNull SettingDefinition<T> definition, @NotNull FormField field) {
        Object resolved = field.resolveValue();
        T value = resolved == null ? null : definition.cast(resolved);

        if (!Objects.equals(values.find(definition.getKey()), value)) {
            values.set(definition.getKey(), value);
        }
    }


    private final @NotNull SettingsSchema schema;
    private final @NotNull Map<@NotNull String, @NotNull FormField> fieldsByKey;
    private final @NotNull List<@NotNull FormField> fields;

    /**
     * Creates a {@link SettingsForm} instance.
     *
     * @param schema      the settings of the fields
     * @param fieldsByKey the fields by setting key, in schema order
     */
    private SettingsForm(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, @NotNull FormField> fieldsByKey) {
        this.schema      = schema;
        this.fieldsByKey = fieldsByKey;
        this.fields      = List.copyOf(fieldsByKey.values());
    }

    /**
     * @return the settings the form holds a field of, in the order of the fields
     */
    public @NotNull SettingsSchema getSchema() {
        return this.schema;
    }

    /**
     * @return the fields in schema order
     */
    public @NotNull List<@NotNull FormField> getFields() {
        return this.fields;
    }

    /**
     * Finds the field of a setting.
     *
     * @param key the setting key
     * @return the field, or {@code null} when the schema has no such setting
     */
    public @Nullable FormField findField(@NotNull String key) {
        return this.fieldsByKey.get(key);
    }

    /**
     * Returns the field of a setting.
     *
     * @param key the setting's key
     * @return the field
     * @throws IllegalArgumentException if the form has no field of the setting
     */
    public @NotNull FormField getField(@NotNull SettingKey<?> key) {
        FormField field = this.fieldsByKey.get(key.getName());

        if (field == null) {
            throw Exceptions.newIllegalArgumentException("The form has no setting {0}.", key);
        }

        return field;
    }

    /**
     * @return the number of fields whose last validation found a problem
     */
    public int getInvalidCount() {
        int count = 0;

        for (FormField field : this.fields) {
            if (!field.isValid()) {
                count++;
            }
        }

        return count;
    }

    /**
     * @return {@code true} if every field is valid, {@code false} otherwise
     */
    public boolean isValid() {
        return this.getInvalidCount() == 0;
    }

    /**
     * Validates every field again.
     */
    public void validate() {
        for (FormField field : this.fields) {
            field.validate();
        }
    }

    /**
     * Sets every field of a non-shared setting to its setting's default value. Fields of shared settings keep their values.
     */
    public void resetToDefaults() {
        for (FormField field : this.fields) {
            if (field.getDefinition().findSharedName() == null) {
                field.setInput(findDefaultValue(field.getDefinition()));
            }
        }
    }

    /**
     * Sets the field values on typed values. Only settings whose value differs from the field's resolved value ({@link FormField#resolveValue})
     * are set.
     *
     * @param values the values of the form's schema
     * @throws IllegalStateException    if a field is not valid
     * @throws IllegalArgumentException if the values' schema has no setting of a field
     */
    public void applyTo(@NotNull SettingValues values) {
        if (!this.isValid()) {
            throw Exceptions.newIllegalStateException("The form has {0} invalid fields.", this.getInvalidCount());
        }

        for (FormField field : this.fields) {
            applyValue(values, field.getDefinition(), field);
        }
    }

    /**
     * Returns the values to save by setting key, in schema order: every field that has a value, except a field of a non-shared setting that holds
     * its setting's default ({@link FormField#isDefault}). A shared field always keeps its value.
     *
     * @return the JSON values by key
     */
    public @NotNull Map<@NotNull String, @NotNull Object> toSavedValues() {
        Map<String, Object> savedValues = new LinkedHashMap<>();

        for (Map.Entry<String, FormField> entry : this.fieldsByKey.entrySet()) {
            FormField field = entry.getValue();
            Object value = field.findValue();

            if (value != null && (field.getDefinition().findSharedName() != null || !field.isDefault())) {
                savedValues.put(entry.getKey(), value);
            }
        }

        return savedValues;
    }

    /**
     * Saves the values: the mod's own settings to its settings value file and the shared settings to the shared settings value file. Saved
     * settings without a field in the form keep their values ({@link SettingValueStore#write(SettingsSchema, Map)}).
     *
     * @param store the mod's setting value store
     * @throws IOException            if a file cannot be read or written
     * @throws SettingValuesException if the existing shared settings value file is not valid
     */
    public void save(@NotNull SettingValueStore store) throws IOException, SettingValuesException {
        store.write(this.schema, this.toSavedValues());
    }
}

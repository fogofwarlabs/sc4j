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
 * Holds a settings form generated from a settings schema: one {@link FormField} per setting, in schema order. The launcher's pre-run form fills
 * it from the saved values ({@link SettingValueStore#read()}) and saves it ({@link #save}); an in-game options form fills it from the typed values
 * of a running mod ({@link #create(SettingValues)}) and sets them back ({@link #applyTo}). The views of either show the fields; the form holds no
 * view. The field of a shared setting ({@code shared}) can be one field for the forms of every mod that declares the same shared name, so a
 * change in one form is the value of all.
 * <p>
 * Validation is the declarative validation of the settings only. A required setting without a value or a value that fails its checks makes the
 * form invalid ({@link #isValid()}), which blocks a start or an apply.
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
     * Creates a {@link SettingsForm} instance for a schema and the saved values. A shared setting uses the field of its shared name when
     * another form created one, otherwise its new field becomes the field of that name.
     *
     * @param schema       the settings schema
     * @param savedValues  the saved values by key ({@link SettingValueStore#read()})
     * @param sharedFields the fields of the shared settings by shared name, which the forms of every mod share; receives the new ones
     * @return the created {@link SettingsForm} instance, every field validated
     */
    public static @NotNull SettingsForm create(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, ?> savedValues,
                                               @NotNull Map<@NotNull String, @NotNull FormField> sharedFields) {
        Map<String, FormField> fields = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            String sharedName = definition.getSharedName();
            FormField field = sharedName == null ? null : sharedFields.get(sharedName);

            if (field == null) {
                Object saved = savedValues.get(definition.getName());

                field = new FormField(definition, saved != null ? saved : getDefaultValue(definition));
            }

            if (sharedName != null) {
                sharedFields.putIfAbsent(sharedName, field);
            }

            fields.put(definition.getName(), field);
        }

        return new SettingsForm(schema, fields);
    }

    /**
     * Creates a {@link SettingsForm} instance for the typed values of a running mod, such as its in-game options: every field holds the current
     * value of its setting.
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
     * Creates a {@link SettingsForm} instance for some settings of the typed values of a running mod, such as the ones an options dialog shows:
     * every field holds the current value of its setting, and applying the form sets these settings only.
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

        return value != null ? definition.toJson(value) : getDefaultValue(definition);
    }

    /**
     * Returns the value a field starts with when nothing is saved: the setting's default, and {@code false} for a {@code boolean} setting without
     * a default (an unchecked box).
     *
     * @param definition the setting
     * @return the value in the settings value file's form, or {@code null} for an empty field
     */
    private static <T> @Nullable Object getDefaultValue(@NotNull SettingDefinition<T> definition) {
        T defaultValue = definition.getDefaultValue();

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
     * @return {@code true} if every field is valid, so the mod may start or the values may be applied, {@code false} otherwise
     */
    public boolean isValid() {
        return this.getInvalidCount() == 0;
    }

    /**
     * Validates every field again, for example after files changed on disk; {@link #isValid()} tells the result.
     */
    public void validate() {
        for (FormField field : this.fields) {
            field.validate();
        }
    }

    /**
     * Sets every field of the mod's own settings back to its setting's default value; the shared settings, which other mods use too, stay.
     */
    public void resetToDefaults() {
        for (FormField field : this.fields) {
            if (field.getDefinition().getSharedName() == null) {
                field.setInput(getDefaultValue(field.getDefinition()));
            }
        }
    }

    /**
     * Sets the values of the fields as typed values: each setting whose value differs from its field's gets the field's value
     * ({@link FormField#resolveValue}), so the listeners of the values hear the changed settings only.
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
     * Returns the values as the settings are saved: every field that has a value, by setting key, in schema order, except a field of the mod's
     * own settings that holds its setting's default ({@link FormField#isDefault}), so the setting follows its default, also one a later version
     * of the mod gives it. A shared field keeps its value, as other mods read it.
     *
     * @return the JSON values by key
     */
    public @NotNull Map<@NotNull String, @NotNull Object> toSavedValues() {
        Map<String, Object> savedValues = new LinkedHashMap<>();

        for (Map.Entry<String, FormField> entry : this.fieldsByKey.entrySet()) {
            FormField field = entry.getValue();
            Object value = field.getValue();

            if (value != null && (field.getDefinition().getSharedName() != null || !field.isDefault())) {
                savedValues.put(entry.getKey(), value);
            }
        }

        return savedValues;
    }

    /**
     * Saves the values: the mod's own settings to its settings value file and the shared settings to the shared settings value file. The settings
     * of the store that the form holds no field of keep their saved values ({@link SettingValueStore#write(SettingsSchema, Map)}), for example
     * the engine settings the launcher's form does not show.
     *
     * @param store the mod's setting value store
     * @throws IOException            if a file cannot be read or written
     * @throws SettingValuesException if the existing shared settings value file is not valid
     */
    public void save(@NotNull SettingValueStore store) throws IOException, SettingValuesException {
        store.write(this.schema, this.toSavedValues());
    }
}

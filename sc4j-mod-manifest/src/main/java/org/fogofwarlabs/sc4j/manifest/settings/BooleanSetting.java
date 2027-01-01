package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Defines a {@code boolean} setting; it has no check beyond its type.
 */
public final class BooleanSetting extends SettingDefinition<Boolean> {
    /**
     * Creates a {@link BooleanSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     */
    public BooleanSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                          boolean required, @Nullable Boolean defaultValue, @Nullable LocalizedText message) {
        super(SettingKey.of(key, Boolean.class), label, description, required, defaultValue, message);
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.BOOLEAN;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull BooleanSetting withDefaultValue(@Nullable Boolean defaultValue) {
        return new BooleanSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage());
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the value, or {@code null} if the JSON value is not {@code true} or {@code false}
     */
    @Override
    public @Nullable Boolean convert(@NotNull Object json) {
        return json instanceof Boolean flag ? flag : null;
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the boolean
     */
    @Override
    public @NotNull Object toJson(@NotNull Boolean value) {
        return value;
    }

    /**
     * Runs the type's declarative checks on a value. A boolean value has none.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull Boolean value, @NotNull ValidationResult.Builder problems) {
        // A boolean of the right type is always valid.
    }
}

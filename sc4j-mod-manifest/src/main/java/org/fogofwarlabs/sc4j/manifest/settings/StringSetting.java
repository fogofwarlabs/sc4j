package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * Defines a {@code string} setting: the whole value must match the optional regular expression {@code pattern}.
 */
public final class StringSetting extends SettingDefinition<String> {
    private final @Nullable Pattern pattern;

    /**
     * Creates a {@link StringSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param pattern      the regular expression the whole value must match, or {@code null} for any text
     */
    public StringSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                         boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                         @Nullable Pattern pattern) {
        super(SettingKey.of(key, String.class), label, description, required, defaultValue, message);

        this.pattern = pattern;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.STRING;
    }

    /**
     * @return the regular expression the whole value must match ({@code pattern}), or {@code null} for any text
     */
    public @Nullable Pattern findPattern() {
        return this.pattern;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull StringSetting withDefaultValue(@Nullable String defaultValue) {
        return new StringSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                 this.pattern);
    }

    /**
     * Describes what the checks expect: the pattern, empty without one.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the expectation
     */
    @Override
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        Pattern pattern = this.pattern;

        return pattern == null ? "" : pattern.pattern();
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the value, or {@code null} if the JSON value is not a string
     */
    @Override
    public @Nullable String convert(@NotNull Object json) {
        return json instanceof String text ? text : null;
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the string
     */
    @Override
    public @NotNull Object toJson(@NotNull String value) {
        return value;
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull String value, @NotNull ValidationResult.Builder problems) {
        if (this.pattern != null && !this.pattern.matcher(value).matches()) {
            problems.addCheckFailure(ProblemCode.VALUE_PATTERN, this.getName(), this.findMessage(),
                                     "{0} does not match the pattern {1}.", value, this.pattern.pattern());
        }
    }
}

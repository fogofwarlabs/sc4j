package org.fogofwarlabs.sc4j.manifest.settings.form;

import org.fogofwarlabs.sc4j.manifest.settings.DecimalSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingType;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the value of one form field and its validation result. The value is kept in the form the settings value file stores (a path or other
 * text, {@code true}/{@code false}, a whole number, a decimal number, a list or a map), so the declarative checks of the setting
 * ({@link SettingDefinition#validate}) validate exactly what will be saved.
 * <p>
 * A field without a value uses the setting's default, as the runtime does.
 */
public final class FormField {
    private static <T> @NotNull Object toJson(@NotNull SettingDefinition<T> definition, @NotNull Object value) {
        return definition.toJson(definition.cast(value));
    }


    private final @NotNull SettingDefinition<?> definition;

    private @Nullable Object value;
    private @NotNull ValidationResult result;

    /**
     * Creates a {@link FormField} instance and validates its first value.
     *
     * @param definition the setting the field edits
     * @param value      the first value, in the settings value file's form, or {@code null} for none
     */
    public FormField(@NotNull SettingDefinition<?> definition, @Nullable Object value) {
        this.definition = definition;

        this.value  = value;
        this.result = this.check();
    }

    /**
     * @return the setting the field edits
     */
    public @NotNull SettingDefinition<?> getDefinition() {
        return this.definition;
    }

    /**
     * @return the current value in the settings value file's form, or {@code null} when the field is empty
     */
    public @Nullable Object getValue() {
        return this.value;
    }

    /**
     * Returns the value the setting gets from the field: the converted current value, or the setting's default when the field is empty.
     *
     * @return the value of the setting's Java type, or {@code null} when the field is empty and there is no default, or the value has the wrong type
     */
    public @Nullable Object resolveValue() {
        return this.definition.resolve(this.value);
    }

    /**
     * @return {@code true} if the setting has a default value and the field holds it, {@code false} otherwise
     */
    public boolean isDefault() {
        Object defaultValue = this.definition.getDefaultValue();
        Object current = this.value;

        return defaultValue != null && current != null && defaultValue.equals(this.definition.convert(current));
    }

    /**
     * Returns the text a text control shows for the current value.
     *
     * @return the value as text, empty when the field has no value
     */
    public @NotNull String getText() {
        return this.value == null ? "" : String.valueOf(this.value);
    }

    /**
     * Converts a value of the setting's Java type to the form the field holds, for example a choice a view offers.
     *
     * @param value the value of the setting's Java type
     * @return the value in the settings value file's form
     * @throws IllegalArgumentException if the value does not have the setting's Java type
     */
    public @NotNull Object toJson(@NotNull Object value) {
        return toJson(this.definition, value);
    }

    /**
     * @return the result of the last validation
     */
    public @NotNull ValidationResult getResult() {
        return this.result;
    }

    /**
     * @return {@code true} if the last validation found no problem, {@code false} otherwise
     */
    public boolean isValid() {
        return this.result.isValid();
    }

    /**
     * Returns the first problem of the last validation, which a view describes to the user.
     *
     * @return the problem, or {@code null} when the value is valid
     */
    public @Nullable ValidationProblem findProblem() {
        List<ValidationProblem> problems = this.result.getProblems();

        return problems.isEmpty() ? null : problems.getFirst();
    }

    /**
     * Sets the value a control entered and validates it. Blank text means no value; the text of an {@code integer} setting becomes a whole
     * number and the text of a {@code decimal} setting a decimal number when it is one (otherwise the text fails the type check). An input that
     * is no text, a {@link Boolean}, a {@link Long}, a {@link Double}, a list or a map, is kept as it is.
     *
     * @param input the entered text or a value in the settings value file's form, or {@code null} for no value
     * @return {@code true} if the new value is valid, {@code false} otherwise
     */
    public boolean setInput(@Nullable Object input) {
        this.value  = this.normalize(input);
        this.result = this.check();

        return this.result.isValid();
    }

    /**
     * Validates the current value again, for example after files changed on disk.
     */
    public void validate() {
        this.result = this.check();
    }

    private @Nullable Object normalize(@Nullable Object input) {
        if (!(input instanceof String text)) {
            return input;
        }

        String stripped = text.strip();

        if (stripped.isEmpty()) {
            return null;
        }

        if (this.definition.getType() == SettingType.INTEGER) {
            try {
                return Long.parseLong(stripped);
            } catch (NumberFormatException exception) {
                return text;
            }
        }

        if (this.definition instanceof DecimalSetting decimal) {
            Double number = decimal.parse(stripped);

            return number != null ? number : text;
        }

        return this.definition.getType() == SettingType.STRING ? text : stripped;
    }

    private @NotNull ValidationResult check() {
        ValidationResult.Builder problems = new ValidationResult.Builder();

        this.definition.validate(this.value, problems);

        return problems.build();
    }
}

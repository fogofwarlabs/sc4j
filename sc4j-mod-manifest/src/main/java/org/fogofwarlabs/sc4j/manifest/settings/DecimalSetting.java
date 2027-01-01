package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * Defines a {@code decimal} setting, declared in code: a finite number within the optional minimum and maximum, both inclusive. A whole JSON
 * number is a decimal value too. The text form ({@link #parse}) is the number in decimal digits with an optional sign, decimal point and
 * exponent, such as {@code -2}, {@code 0.5} or {@code 1.5E3}.
 */
public final class DecimalSetting extends SettingDefinition<Double> {
    private static final @NotNull Pattern NUMBER = Pattern.compile("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?");

    /**
     * Reads a number of the text form.
     *
     * @param text the text, such as {@code 1.5}
     * @return the number, or {@code null} if the text is no finite decimal number
     */
    static @Nullable Double parseNumber(@NotNull String text) {
        if (!NUMBER.matcher(text).matches()) {
            return null;
        }

        double number = Double.parseDouble(text);

        return Double.isFinite(number) ? number : null;
    }


    private final @Nullable Double minimum;
    private final @Nullable Double maximum;

    /**
     * Creates a {@link DecimalSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param minimum      the smallest allowed value, or {@code null} for no lower bound
     * @param maximum      the largest allowed value, or {@code null} for no upper bound
     * @throws IllegalArgumentException if a bound is not finite or the minimum is above the maximum
     */
    public DecimalSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                          boolean required, @Nullable Double defaultValue, @Nullable LocalizedText message,
                          @Nullable Double minimum, @Nullable Double maximum) {
        super(SettingKey.of(key, Double.class), label, description, required, defaultValue, message);

        if (minimum != null && !Double.isFinite(minimum) || maximum != null && !Double.isFinite(maximum)) {
            throw Exceptions.newIllegalArgumentException("The decimal setting {0} has a bound that is not finite.", key);
        }

        if (minimum != null && maximum != null && minimum > maximum) {
            throw Exceptions.newIllegalArgumentException("The decimal setting {0} has min {1} above max {2}.", key, minimum, maximum);
        }

        this.minimum = minimum;
        this.maximum = maximum;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.DECIMAL;
    }

    /**
     * @return the smallest allowed value, or {@code null} for no lower bound
     */
    public @Nullable Double findMinimum() {
        return this.minimum;
    }

    /**
     * @return the largest allowed value, or {@code null} for no upper bound
     */
    public @Nullable Double findMaximum() {
        return this.maximum;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull DecimalSetting withDefaultValue(@Nullable Double defaultValue) {
        return new DecimalSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                  this.minimum, this.maximum);
    }

    /**
     * Describes what the checks expect: the range.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the expectation
     */
    @Override
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        return describeRange(this.minimum, this.maximum);
    }

    /**
     * Reads the text form of a value.
     *
     * @param text the text, such as {@code 1.5}
     * @return the value, or {@code null} if the text is no finite decimal number
     */
    public @Nullable Double parse(@NotNull String text) {
        return parseNumber(text);
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the value, or {@code null} if the JSON value is not a finite number
     */
    @Override
    public @Nullable Double convert(@NotNull Object json) {
        if (json instanceof Long number) {
            return number.doubleValue();
        }

        return json instanceof Double number && Double.isFinite(number) ? number : null;
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the number as a {@link Double}
     */
    @Override
    public @NotNull Object toJson(@NotNull Double value) {
        return value;
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull Double value, @NotNull ValidationResult.Builder problems) {
        double number = value;

        if (!Double.isFinite(number)) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(), "{0} is not a finite number.", number);
        } else if (this.minimum != null && number < this.minimum) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is below the minimum {1}.", number, this.minimum);
        } else if (this.maximum != null && number > this.maximum) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is above the maximum {1}.", number, this.maximum);
        }
    }
}

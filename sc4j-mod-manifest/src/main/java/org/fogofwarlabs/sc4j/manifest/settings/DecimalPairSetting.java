package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Defines a {@code decimalPair} setting, declared in code: two decimal numbers written as one text with the setting's separator between them,
 * such as {@code 3850,3800.5} (separator {@code ,}) or {@code 1.5x2.25} (separator {@code x}). Each number is finite and lies within the same
 * number of the optional minimum and maximum, both inclusive. The JSON value and the command line value are the text ({@link #format}); each
 * number has the text form of a {@link DecimalSetting#parse decimal}.
 */
public final class DecimalPairSetting extends SettingDefinition<DecimalPair> {
    private static final @NotNull String NUMBER_CHARACTERS = "+-.eE";

    private static boolean isFinite(@Nullable DecimalPair pair) {
        return pair == null || Double.isFinite(pair.getFirst()) && Double.isFinite(pair.getSecond());
    }


    private final char separator;
    private final @Nullable DecimalPair minimum;
    private final @Nullable DecimalPair maximum;

    /**
     * Creates a {@link DecimalPairSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param separator    the character between the two numbers of the text, such as {@code ,} or {@code x}
     * @param minimum      the smallest allowed first and second number, or {@code null} for no lower bound
     * @param maximum      the largest allowed first and second number, or {@code null} for no upper bound
     * @throws IllegalArgumentException if a number may contain the separator, a bound is not finite or a minimum number is above the maximum one
     */
    public DecimalPairSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                              boolean required, @Nullable DecimalPair defaultValue, @Nullable LocalizedText message,
                              char separator, @Nullable DecimalPair minimum, @Nullable DecimalPair maximum) {
        super(SettingKey.of(key, DecimalPair.class), label, description, required, defaultValue, message);

        if (Character.isDigit(separator) || NUMBER_CHARACTERS.indexOf(separator) >= 0) {
            throw Exceptions.newIllegalArgumentException("The decimal pair setting {0} has the separator {1}, which a number may contain.",
                                                         key, separator);
        }

        if (!isFinite(minimum) || !isFinite(maximum)) {
            throw Exceptions.newIllegalArgumentException("The decimal pair setting {0} has a bound that is not finite.", key);
        }

        if (minimum != null && maximum != null && (minimum.getFirst() > maximum.getFirst() || minimum.getSecond() > maximum.getSecond())) {
            throw Exceptions.newIllegalArgumentException("The decimal pair setting {0} has min {1} above max {2}.", key, minimum, maximum);
        }

        this.separator = separator;
        this.minimum   = minimum;
        this.maximum   = maximum;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.DECIMAL_PAIR;
    }

    /**
     * @return the character between the two numbers of the text
     */
    public char getSeparator() {
        return this.separator;
    }

    /**
     * @return the smallest allowed first and second number, or {@code null} for no lower bound
     */
    public @Nullable DecimalPair findMinimum() {
        return this.minimum;
    }

    /**
     * @return the largest allowed first and second number, or {@code null} for no upper bound
     */
    public @Nullable DecimalPair findMaximum() {
        return this.maximum;
    }


    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull DecimalPairSetting withDefaultValue(@Nullable DecimalPair defaultValue) {
        return new DecimalPairSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                      this.separator, this.minimum, this.maximum);
    }

    /**
     * Describes what the checks expect: the range, each bound in its text form.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the expectation
     */
    @Override
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        DecimalPair minimum = this.minimum;
        DecimalPair maximum = this.maximum;

        return describeRange(minimum == null ? null : this.format(minimum), maximum == null ? null : this.format(maximum));
    }

    /**
     * Reads the text form of a value: the first number, the separator and the second number, with nothing else.
     *
     * @param text the text, such as {@code 1.5,2.25}
     * @return the value, or {@code null} if the text is not two finite decimal numbers joined by the separator
     */
    public @Nullable DecimalPair parse(@NotNull String text) {
        int index = text.indexOf(this.separator);

        if (index < 0) {
            return null;
        }

        Double first = DecimalSetting.parseNumber(text.substring(0, index));
        Double second = DecimalSetting.parseNumber(text.substring(index + 1));

        return first != null && second != null ? new DecimalPair(first, second) : null;
    }

    /**
     * Writes the text form of a value, which {@link #parse} reads back to the same numbers.
     *
     * @param value the value
     * @return the text: the first number, the separator and the second number, each as {@link Double#toString(double)} writes it
     */
    public @NotNull String format(@NotNull DecimalPair value) {
        return Double.toString(value.getFirst()) + this.separator + value.getSecond();
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the value, or {@code null} if the JSON value is not a text of two finite decimal numbers joined by the separator
     */
    @Override
    public @Nullable DecimalPair convert(@NotNull Object json) {
        return json instanceof String text ? this.parse(text) : null;
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the text form ({@link #format})
     */
    @Override
    public @NotNull Object toJson(@NotNull DecimalPair value) {
        return this.format(value);
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull DecimalPair value, @NotNull ValidationResult.Builder problems) {
        DecimalPair lowest = this.minimum;
        DecimalPair highest = this.maximum;

        if (!isFinite(value)) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(), "{0} is not a pair of finite numbers.", value);
        } else if (lowest != null && (value.getFirst() < lowest.getFirst() || value.getSecond() < lowest.getSecond())) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is below the minimum {1}.", this.format(value), this.format(lowest));
        } else if (highest != null && (value.getFirst() > highest.getFirst() || value.getSecond() > highest.getSecond())) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is above the maximum {1}.", this.format(value), this.format(highest));
        }
    }
}

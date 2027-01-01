package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Defines a {@code pair} setting, declared in code: two integers written as one text with the setting's separator between them, such as the size
 * {@code 640x480} (separator {@code x}) or the position {@code 12,34} (separator {@code ,}). Each integer lies within the same integer of the
 * optional minimum and maximum, both inclusive. The JSON value and the command line value are the text ({@link #format}); each integer is a 32-bit
 * integer in decimal digits with an optional sign.
 */
public final class PairSetting extends SettingDefinition<IntegerPair> {
    private static final char PLUS_SIGN = '+';
    private static final char MINUS_SIGN = '-';

    private final char separator;
    private final @Nullable IntegerPair minimum;
    private final @Nullable IntegerPair maximum;

    /**
     * Creates a {@link PairSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param separator    the character between the two integers of the text, such as {@code x} or {@code ,}
     * @param minimum      the smallest allowed first and second integer, or {@code null} for no lower bound
     * @param maximum      the largest allowed first and second integer, or {@code null} for no upper bound
     * @throws IllegalArgumentException if the separator is a digit or a sign, or an integer of the minimum is above that of the maximum
     */
    public PairSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                       boolean required, @Nullable IntegerPair defaultValue, @Nullable LocalizedText message,
                       char separator, @Nullable IntegerPair minimum, @Nullable IntegerPair maximum) {
        super(SettingKey.of(key, IntegerPair.class), label, description, required, defaultValue, message);

        if (Character.isDigit(separator) || separator == PLUS_SIGN || separator == MINUS_SIGN) {
            throw Exceptions.newIllegalArgumentException("The pair setting {0} has the separator {1}, which an integer may contain.", key, separator);
        }

        if (minimum != null && maximum != null && (minimum.getFirst() > maximum.getFirst() || minimum.getSecond() > maximum.getSecond())) {
            throw Exceptions.newIllegalArgumentException("The pair setting {0} has min {1} above max {2}.", key, minimum, maximum);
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
        return SettingType.PAIR;
    }

    /**
     * @return the character between the two integers of the text
     */
    public char getSeparator() {
        return this.separator;
    }

    /**
     * @return the smallest allowed first and second integer, or {@code null} for no lower bound
     */
    public @Nullable IntegerPair findMinimum() {
        return this.minimum;
    }

    /**
     * @return the largest allowed first and second integer, or {@code null} for no upper bound
     */
    public @Nullable IntegerPair findMaximum() {
        return this.maximum;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull PairSetting withDefaultValue(@Nullable IntegerPair defaultValue) {
        return new PairSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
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
        IntegerPair minimum = this.minimum;
        IntegerPair maximum = this.maximum;

        return describeRange(minimum == null ? null : this.format(minimum), maximum == null ? null : this.format(maximum));
    }

    /**
     * Reads the text form of a value: the first integer, the separator and the second integer, with nothing else.
     *
     * @param text the text, such as {@code 640x480}
     * @return the value, or {@code null} if the text is not two 32-bit integers joined by the separator
     */
    public @Nullable IntegerPair parse(@NotNull String text) {
        int index = text.indexOf(this.separator);

        if (index < 0) {
            return null;
        }

        try {
            return new IntegerPair(Integer.parseInt(text.substring(0, index)), Integer.parseInt(text.substring(index + 1)));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Writes the text form of a value, which {@link #parse} reads back.
     *
     * @param value the value
     * @return the text: the first integer, the separator and the second integer
     */
    public @NotNull String format(@NotNull IntegerPair value) {
        return Integer.toString(value.getFirst()) + this.separator + value.getSecond();
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the value, or {@code null} if the JSON value is not a text of two integers joined by the separator
     */
    @Override
    public @Nullable IntegerPair convert(@NotNull Object json) {
        return json instanceof String text ? this.parse(text) : null;
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the text form ({@link #format})
     */
    @Override
    public @NotNull Object toJson(@NotNull IntegerPair value) {
        return this.format(value);
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull IntegerPair value, @NotNull ValidationResult.Builder problems) {
        IntegerPair lowest = this.minimum;
        IntegerPair highest = this.maximum;

        if (lowest != null && (value.getFirst() < lowest.getFirst() || value.getSecond() < lowest.getSecond())) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is below the minimum {1}.", this.format(value), this.format(lowest));
        } else if (highest != null && (value.getFirst() > highest.getFirst() || value.getSecond() > highest.getSecond())) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is above the maximum {1}.", this.format(value), this.format(highest));
        }
    }
}

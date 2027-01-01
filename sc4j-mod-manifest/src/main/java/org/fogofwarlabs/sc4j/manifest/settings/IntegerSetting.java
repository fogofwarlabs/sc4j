package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Defines an {@code integer} setting: the value must lie within the optional {@code min} and {@code max}, both inclusive. Some values may have
 * labels that a form shows in place of the number ({@code valueLabels}, {@link #withValueLabels}), such as {@code None} for {@code 0}.
 */
public final class IntegerSetting extends SettingDefinition<Integer> {
    private final @Nullable Integer minimum;
    private final @Nullable Integer maximum;

    private final @NotNull Map<@NotNull Integer, @NotNull LocalizedText> valueLabels;

    /**
     * Creates an {@link IntegerSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param minimum      the smallest allowed value, or {@code null} for no lower bound
     * @param maximum      the largest allowed value, or {@code null} for no upper bound
     * @throws IllegalArgumentException if the minimum is above the maximum
     */
    public IntegerSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                          boolean required, @Nullable Integer defaultValue, @Nullable LocalizedText message,
                          @Nullable Integer minimum, @Nullable Integer maximum) {
        this(key, label, description, required, defaultValue, message, minimum, maximum, Map.of());
    }

    /**
     * Creates an {@link IntegerSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the value used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param minimum      the smallest allowed value, or {@code null} for no lower bound
     * @param maximum      the largest allowed value, or {@code null} for no upper bound
     * @param valueLabels  the labels of some values
     * @throws IllegalArgumentException if the minimum is above the maximum, or a labelled value is outside the range
     */
    private IntegerSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                           boolean required, @Nullable Integer defaultValue, @Nullable LocalizedText message,
                           @Nullable Integer minimum, @Nullable Integer maximum, @NotNull Map<@NotNull Integer, @NotNull LocalizedText> valueLabels) {
        super(SettingKey.of(key, Integer.class), label, description, required, defaultValue, message);

        if (minimum != null && maximum != null && minimum > maximum) {
            throw Exceptions.newIllegalArgumentException("The integer setting {0} has min {1} above max {2}.", key, minimum, maximum);
        }

        for (int value : valueLabels.keySet()) {
            if ((minimum != null && value < minimum) || (maximum != null && value > maximum)) {
                throw Exceptions.newIllegalArgumentException("The integer setting {0} labels {1} outside its range.", key, value);
            }
        }

        this.minimum = minimum;
        this.maximum = maximum;

        this.valueLabels = Map.copyOf(valueLabels);
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.INTEGER;
    }

    /**
     * @return the smallest allowed value ({@code min}), or {@code null} for no lower bound
     */
    public @Nullable Integer findMinimum() {
        return this.minimum;
    }

    /**
     * @return the largest allowed value ({@code max}), or {@code null} for no upper bound
     */
    public @Nullable Integer findMaximum() {
        return this.maximum;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull IntegerSetting withDefaultValue(@Nullable Integer defaultValue) {
        return new IntegerSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                  this.minimum, this.maximum, this.valueLabels);
    }

    /**
     * @return the labels of some values, by value, which a form shows in place of the numbers
     */
    public @NotNull Map<@NotNull Integer, @NotNull LocalizedText> getValueLabels() {
        return this.valueLabels;
    }

    /**
     * Finds the label a form shows for a value in place of the number.
     *
     * @param value the value
     * @return the value's label, or {@code null} when it has none
     */
    public @Nullable LocalizedText findValueLabel(int value) {
        return this.valueLabels.get(value);
    }

    /**
     * Creates the same setting with labels of some values, which a form shows in place of the numbers.
     *
     * @param valueLabels the labels of some values
     * @return the created setting
     * @throws IllegalArgumentException if a labelled value is outside the range
     */
    public @NotNull IntegerSetting withValueLabels(@NotNull Map<@NotNull Integer, @NotNull LocalizedText> valueLabels) {
        return new IntegerSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), this.findDefaultValue(),
                                  this.findMessage(), this.minimum, this.maximum, valueLabels);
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
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the value, or {@code null} if the JSON value is not a number in the 32-bit integer range
     */
    @Override
    public @Nullable Integer convert(@NotNull Object json) {
        return json instanceof Long number && number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE ? Integer.valueOf(number.intValue()) : null;
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the number as a {@link Long}
     */
    @Override
    public @NotNull Object toJson(@NotNull Integer value) {
        return value.longValue();
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull Integer value, @NotNull ValidationResult.Builder problems) {
        int number = value;

        if (this.minimum != null && number < this.minimum) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is below the minimum {1}.", number, this.minimum);
        } else if (this.maximum != null && number > this.maximum) {
            problems.addCheckFailure(ProblemCode.VALUE_RANGE, this.getName(), this.findMessage(),
                                     "{0} is above the maximum {1}.", number, this.maximum);
        }
    }
}

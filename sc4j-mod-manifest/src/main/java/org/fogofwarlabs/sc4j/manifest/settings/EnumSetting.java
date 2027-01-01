package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Defines an {@code enum} setting, declared in code: the value is one constant of an enumeration, saved as the constant's name in lower case
 * ({@link #getOptionName}), for example {@code adaptive} for {@code ADAPTIVE}. A saved name of no constant is not a value of the setting. A
 * form shows each option by its label ({@link #withOptionLabels}), else by its saved name.
 *
 * @param <E> the enumeration
 */
public final class EnumSetting<E extends Enum<E>> extends SettingDefinition<E> {
    /**
     * Returns the saved name of a constant.
     *
     * @param constant the constant
     * @return the constant's name in lower case
     */
    public static @NotNull String getOptionName(@NotNull Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT);
    }


    private final @NotNull List<@NotNull E> options;
    private final @NotNull List<@NotNull String> optionNames;
    private final @NotNull Map<@NotNull E, @NotNull LocalizedText> optionLabels;

    /**
     * Creates an {@link EnumSetting} instance whose options are every constant of the enumeration.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the constant used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param type         the enumeration
     */
    public EnumSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                       boolean required, @Nullable E defaultValue, @Nullable LocalizedText message,
                       @NotNull Class<E> type) {
        this(key, label, description, required, defaultValue, message, type, List.of(type.getEnumConstants()));
    }

    /**
     * Creates an {@link EnumSetting} instance whose options are some constants of the enumeration.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the constant used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param type         the enumeration
     * @param options      the allowed constants, in the order a form shows them
     * @throws IllegalArgumentException if there is no option
     */
    public EnumSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                       boolean required, @Nullable E defaultValue, @Nullable LocalizedText message,
                       @NotNull Class<E> type, @NotNull List<@NotNull E> options) {
        this(key, label, description, required, defaultValue, message, type, options, Map.of());
    }

    /**
     * Creates an {@link EnumSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the constant used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param type         the enumeration
     * @param options      the allowed constants, in the order a form shows them
     * @param optionLabels the labels of some options
     * @throws IllegalArgumentException if there is no option, or a label belongs to no option
     */
    private EnumSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                        boolean required, @Nullable E defaultValue, @Nullable LocalizedText message,
                        @NotNull Class<E> type, @NotNull List<@NotNull E> options, @NotNull Map<@NotNull E, @NotNull LocalizedText> optionLabels) {
        super(SettingKey.of(key, type), label, description, required, defaultValue, message);

        if (options.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The enum setting {0} has no option.", key);
        }

        if (!options.containsAll(optionLabels.keySet())) {
            throw Exceptions.newIllegalArgumentException("The enum setting {0} labels constants that are no option: {1}", key, optionLabels.keySet());
        }

        List<String> names = new ArrayList<>();

        for (E option : options) {
            names.add(getOptionName(option));
        }

        this.options      = List.copyOf(options);
        this.optionNames  = List.copyOf(names);
        this.optionLabels = Map.copyOf(optionLabels);
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.ENUM;
    }

    /**
     * @return the allowed constants, in the order a form shows them
     */
    public @NotNull List<@NotNull E> getOptions() {
        return this.options;
    }

    /**
     * @return the saved names of the allowed constants, in the order a form shows them
     */
    public @NotNull List<@NotNull String> getOptionNames() {
        return this.optionNames;
    }

    /**
     * Returns the label a form shows for an option.
     *
     * @param option the option
     * @return the option's label, or its saved name in every language when it has none
     */
    public @NotNull LocalizedText getOptionLabel(@NotNull E option) {
        LocalizedText label = this.optionLabels.get(option);

        return label != null ? label : LocalizedText.of(Map.of(LocalizedText.FALLBACK_LANGUAGE, getOptionName(option)));
    }

    /**
     * Creates the same setting with labels of its options, which a form shows in place of the saved names.
     *
     * @param optionLabels the labels of some options
     * @return the created setting
     * @throws IllegalArgumentException if a label belongs to no option
     */
    public @NotNull EnumSetting<E> withOptionLabels(@NotNull Map<@NotNull E, @NotNull LocalizedText> optionLabels) {
        return new EnumSetting<>(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), this.findDefaultValue(), this.findMessage(),
                                 this.getKey().getValueType(), this.options, optionLabels);
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull EnumSetting<E> withDefaultValue(@Nullable E defaultValue) {
        return new EnumSetting<>(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                 this.getKey().getValueType(), this.options, this.optionLabels);
    }

    /**
     * Describes what the checks expect: the labels of the options in a language.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the options' labels, separated by commas
     */
    @Override
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        List<String> labels = new ArrayList<>();

        for (E option : this.options) {
            labels.add(this.getOptionLabel(option).get(language));
        }

        return String.join(LIST_SEPARATOR, labels);
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the constant, or {@code null} if the JSON value is not the saved name of a constant of the enumeration
     */
    @Override
    public @Nullable E convert(@NotNull Object json) {
        if (!(json instanceof String text)) {
            return null;
        }

        for (E constant : this.getKey().getValueType().getEnumConstants()) {
            if (getOptionName(constant).equals(text)) {
                return constant;
            }
        }

        return null;
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the constant's saved name
     */
    @Override
    public @NotNull Object toJson(@NotNull E value) {
        return getOptionName(value);
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull E value, @NotNull ValidationResult.Builder problems) {
        if (!this.options.contains(value)) {
            problems.addCheckFailure(ProblemCode.VALUE_OPTION, this.getName(), this.findMessage(),
                                     "{0} is not one of {1}.", getOptionName(value), this.optionNames);
        }
    }
}

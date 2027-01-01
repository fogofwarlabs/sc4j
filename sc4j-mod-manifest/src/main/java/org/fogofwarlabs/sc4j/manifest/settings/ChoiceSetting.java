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
 * Defines a {@code choice} setting: the value must be one of the {@code options}.
 * <p>
 * With {@code localeDefault} the options name locales, such as {@code enUS} or {@code ko-KR}, and the default is the option of the locale the
 * setting is resolved for ({@link #withLocale}, {@link #findOption}), else the declared {@code default}. A form shows each option by its label
 * ({@code optionLabels}, {@link #withOptionLabels}), else by the option itself.
 */
public final class ChoiceSetting extends SettingDefinition<String> {
    private static final @NotNull String SEPARATORS = "[-_]";

    private final @NotNull List<@NotNull String> options;
    private final @NotNull Map<@NotNull String, @NotNull LocalizedText> optionLabels;
    private final boolean localeDefault;

    private final @Nullable Locale locale;

    /**
     * Creates a {@link ChoiceSetting} instance not resolved for a locale.
     *
     * @param key           the key of the value in the settings value file
     * @param label         the label of the form field
     * @param description   the longer description, or {@code null}
     * @param required      whether a value (or a default) must exist before the mod runs
     * @param defaultValue  the option used when none is saved, or {@code null}
     * @param message       the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param options       the allowed values, in the order the form shows them
     * @param localeDefault whether the options name locales and the option of the user's locale is the default
     * @throws IllegalArgumentException if there is no option
     */
    public ChoiceSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                         boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                         @NotNull List<@NotNull String> options, boolean localeDefault) {
        this(key, label, description, required, defaultValue, message, options, Map.of(), localeDefault, null);
    }

    /**
     * Creates a {@link ChoiceSetting} instance.
     *
     * @param key           the key of the value in the settings value file
     * @param label         the label of the form field
     * @param description   the longer description, or {@code null}
     * @param required      whether a value (or a default) must exist before the mod runs
     * @param defaultValue  the option used when none is saved, or {@code null}
     * @param message       the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param options       the allowed values, in the order the form shows them
     * @param optionLabels  the labels of some options
     * @param localeDefault whether the options name locales and the option of the user's locale is the default
     * @param locale        the user's locale the setting is resolved for, or {@code null}
     * @throws IllegalArgumentException if there is no option, or a label belongs to no option
     */
    private ChoiceSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                          boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                          @NotNull List<@NotNull String> options, @NotNull Map<@NotNull String, @NotNull LocalizedText> optionLabels,
                          boolean localeDefault, @Nullable Locale locale) {
        super(SettingKey.of(key, String.class), label, description, required, defaultValue, message);

        if (options.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The choice setting {0} has no option.", key);
        }

        if (!options.containsAll(optionLabels.keySet())) {
            throw Exceptions.newIllegalArgumentException("The choice setting {0} labels values that are no option: {1}", key, optionLabels.keySet());
        }

        this.options       = List.copyOf(options);
        this.optionLabels  = Map.copyOf(optionLabels);
        this.localeDefault = localeDefault;

        this.locale = locale;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.CHOICE;
    }

    /**
     * Returns the value used when none is saved: with {@code localeDefault} the option of the locale the setting is resolved for when there is one.
     *
     * @return the locale's option, otherwise the declared default or {@code null}
     */
    @Override
    public @Nullable String findDefaultValue() {
        Locale resolved = this.locale;
        String localeOption = this.localeDefault && resolved != null ? this.findOption(resolved) : null;

        return localeOption != null ? localeOption : super.findDefaultValue();
    }

    /**
     * @return the allowed values, in the order the form shows them
     */
    public @NotNull List<@NotNull String> getOptions() {
        return this.options;
    }

    /**
     * Returns the label a form shows for an option.
     *
     * @param option the option
     * @return the option's label, or the option itself in every language when it has none
     */
    public @NotNull LocalizedText getOptionLabel(@NotNull String option) {
        LocalizedText label = this.optionLabels.get(option);

        return label != null ? label : LocalizedText.of(Map.of(LocalizedText.FALLBACK_LANGUAGE, option));
    }

    /**
     * @return {@code true} if the options name locales and the option of the user's locale is the default, {@code false} otherwise
     */
    public boolean isLocaleDefault() {
        return this.localeDefault;
    }

    /**
     * @return the user's locale the setting is resolved for, or {@code null} if it is not resolved for a locale
     */
    public @Nullable Locale findLocale() {
        return this.locale;
    }

    /**
     * Finds the option that names a locale: the option of its language and country (such as {@code koKR}, {@code ko-KR} or
     * {@code ko_KR} for Korean in Korea), otherwise the first option of its language. Letter case does not count.
     *
     * @param locale the locale
     * @return the option, or {@code null} when no option names the locale's language
     */
    public @Nullable String findOption(@NotNull Locale locale) {
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        String languageAndCountry = language + locale.getCountry().toLowerCase(Locale.ROOT);
        String languageOption = null;

        if (language.isEmpty()) {
            return null;
        }

        for (String option : this.options) {
            String normalized = option.replaceAll(SEPARATORS, "").toLowerCase(Locale.ROOT);

            if (normalized.equals(languageAndCountry)) {
                return option;
            }

            if (languageOption == null && normalized.startsWith(language)) {
                languageOption = option;
            }
        }

        return languageOption;
    }

    /**
     * Creates the same setting resolved for a user's locale: with {@code localeDefault} its default is the locale's option.
     *
     * @param locale the user's locale
     * @return the created setting
     */
    public @NotNull ChoiceSetting withLocale(@NotNull Locale locale) {
        return new ChoiceSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), super.findDefaultValue(),
                                 this.findMessage(), this.options, this.optionLabels, this.localeDefault, locale);
    }

    /**
     * Creates the same setting with labels of its options, which a form shows in place of the options.
     *
     * @param optionLabels the labels of some options
     * @return the created setting
     * @throws IllegalArgumentException if a label belongs to no option
     */
    public @NotNull ChoiceSetting withOptionLabels(@NotNull Map<@NotNull String, @NotNull LocalizedText> optionLabels) {
        return new ChoiceSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), super.findDefaultValue(),
                                 this.findMessage(), this.options, optionLabels, this.localeDefault, this.locale);
    }

    /**
     * Creates the same setting with another default value, resolved for the same locale; the schema reader converts the manifest's
     * {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull ChoiceSetting withDefaultValue(@Nullable String defaultValue) {
        return new ChoiceSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                 this.options, this.optionLabels, this.localeDefault, this.locale);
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

        for (String option : this.options) {
            labels.add(this.getOptionLabel(option).get(language));
        }

        return String.join(LIST_SEPARATOR, labels);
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
        if (!this.options.contains(value)) {
            problems.addCheckFailure(ProblemCode.VALUE_OPTION, this.getName(), this.findMessage(), "{0} is not one of {1}.", value, this.options);
        }
    }
}

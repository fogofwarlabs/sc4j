package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Defines a {@code choice} setting: the value must be one of the {@code options}.
 * <p>
 * With {@code localeDefault} the options name locales, such as {@code enUS} or {@code ko-KR}, and the default follows the player's locale: the
 * option of the locale the setting is resolved for ({@link #withLocale}, {@link #findOption}), else the declared {@code default}, which is also
 * the default until the setting is resolved. The mod host resolves the run's settings for the run's player locale ({@code ModContext.getLocale()})
 * and the launcher its form for its display language. A value equal to the default is not saved ({@link SettingsSchema}), so the setting keeps
 * following the player's locale until the player chooses another option, and a mod needs no option of its own that stands for that locale.
 */
public final class ChoiceSetting extends SettingDefinition<String> {
    private static final @NotNull String SEPARATORS = "[-_]";

    private final @NotNull List<@NotNull String> options;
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
     * @param localeDefault whether the options name locales and the option of the player's locale is the default
     * @throws IllegalArgumentException if there is no option
     */
    public ChoiceSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                         boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                         @NotNull List<@NotNull String> options, boolean localeDefault) {
        this(key, label, description, required, defaultValue, message, options, localeDefault, null);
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
     * @param localeDefault whether the options name locales and the option of the player's locale is the default
     * @param locale        the player's locale the setting is resolved for, or {@code null}
     * @throws IllegalArgumentException if there is no option
     */
    private ChoiceSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                          boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                          @NotNull List<@NotNull String> options, boolean localeDefault, @Nullable Locale locale) {
        super(SettingKey.of(key, String.class), label, description, required, defaultValue, message);

        if (options.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The choice setting {0} has no option.", key);
        }

        this.options       = List.copyOf(options);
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
    public @Nullable String getDefaultValue() {
        Locale resolved = this.locale;
        String localeOption = this.localeDefault && resolved != null ? this.findOption(resolved) : null;

        return localeOption != null ? localeOption : super.getDefaultValue();
    }

    /**
     * @return the allowed values, in the order the form shows them
     */
    public @NotNull List<@NotNull String> getOptions() {
        return this.options;
    }

    /**
     * @return {@code true} if the options name locales and the option of the player's locale is the default, {@code false} otherwise
     */
    public boolean isLocaleDefault() {
        return this.localeDefault;
    }

    /**
     * @return the player's locale the setting is resolved for, or {@code null} if it is not resolved for a locale
     */
    public @Nullable Locale getLocale() {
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
     * Creates the same setting resolved for a player's locale: with {@code localeDefault} its default is the locale's option.
     *
     * @param locale the player's locale
     * @return the created setting
     */
    public @NotNull ChoiceSetting withLocale(@NotNull Locale locale) {
        return new ChoiceSetting(this.getName(), this.getLabel(), this.getDescription(), this.isRequired(), super.getDefaultValue(),
                                 this.getMessage(), this.options, this.localeDefault, locale);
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
        return new ChoiceSetting(this.getName(), this.getLabel(), this.getDescription(), this.isRequired(), defaultValue, this.getMessage(),
                                 this.options, this.localeDefault, this.locale);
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
     * @param problems receives a problem for each failed check, with this setting's {@link #getMessage() message}
     */
    @Override
    public void check(@NotNull String value, @NotNull ValidationResult.Builder problems) {
        if (!this.options.contains(value)) {
            problems.addCheckFailure(ProblemCode.VALUE_OPTION, this.getName(), this.getMessage(), "{0} is not one of {1}.", value, this.options);
        }
    }
}

package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tests the locale options of a choice setting: the option of a locale and the default from the player's locale the setting is resolved for.
 */
final class ChoiceSettingTest {
    private static final @NotNull List<@NotNull String> LOCALES = List.of("en-US", "de_DE", "es-ES", "esMX", "ko-KR", "zh-TW");
    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Text language"));

    @Test
    void find_option_should_match_language_and_country_before_the_language() {
        ChoiceSetting locale = new ChoiceSetting("locale", LABEL, null, false, "en-US", null, LOCALES, true);

        Assertions.assertEquals("ko-KR", locale.findOption(Locale.KOREA));
        Assertions.assertEquals("ko-KR", locale.findOption(Locale.KOREAN));
        Assertions.assertEquals("esMX", locale.findOption(Locale.of("es", "MX")));
        Assertions.assertEquals("es-ES", locale.findOption(Locale.of("es", "AR")));
        Assertions.assertEquals("de_DE", locale.findOption(Locale.of("de", "AT")));
        Assertions.assertEquals("zh-TW", locale.findOption(Locale.TAIWAN));
        Assertions.assertEquals("en-US", locale.findOption(Locale.UK));
        Assertions.assertNull(locale.findOption(Locale.JAPAN));
        Assertions.assertNull(locale.findOption(Locale.ROOT));
    }

    @Test
    void get_default_value_should_follow_the_resolved_locale_and_fall_back_to_the_declared_default() {
        ChoiceSetting locale = new ChoiceSetting("locale", LABEL, null, false, "en-US", null, LOCALES, true);
        ChoiceSetting fixed = new ChoiceSetting("locale", LABEL, null, false, "en-US", null, LOCALES, false);
        ChoiceSetting korean = locale.withLocale(Locale.KOREA);

        Assertions.assertEquals("en-US", locale.getDefaultValue(), "the declared default until the setting is resolved for a locale");
        Assertions.assertNull(locale.getLocale());
        Assertions.assertEquals(Locale.KOREA, korean.getLocale());
        Assertions.assertEquals("ko-KR", korean.getDefaultValue());
        Assertions.assertEquals("ko-KR", korean.resolve(null));
        Assertions.assertEquals("de_DE", korean.resolve("de_DE"));
        Assertions.assertEquals("en-US", locale.withLocale(Locale.FRANCE).getDefaultValue(), "no option names the locale's language");
        Assertions.assertEquals("en-US", fixed.withLocale(Locale.KOREA).getDefaultValue());
        Assertions.assertEquals("ko-KR", korean.withDefaultValue("de_DE").getDefaultValue(), "a new declared default keeps the locale");
        Assertions.assertEquals("de_DE", korean.withDefaultValue("de_DE").withLocale(Locale.FRANCE).getDefaultValue());
    }
}

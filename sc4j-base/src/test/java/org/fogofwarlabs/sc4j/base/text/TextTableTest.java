package org.fogofwarlabs.sc4j.base.text;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests that a table reads the texts of the current language and follows its change.
 */
final class TextTableTest {
    private static final @NotNull TextCatalog CATALOG = new TextCatalog(
            "org.fogofwarlabs.sc4j.base.text.sample", TextTableTest.class.getClassLoader()
    );

    /**
     * The texts of the sample catalog.
     */
    private enum SampleText implements TranslatedText {
        BACK("sample.back"),
        PLAYERS("sample.players");

        private final @NotNull String key;

        SampleText(@NotNull String key) {
            this.key = key;
        }

        /**
         * @return the key of the text in its catalog
         */
        @Override
        public @NotNull String getTranslationKey() {
            return this.key;
        }
    }

    /**
     * A text that the sample catalog lacks.
     */
    private enum MissingText implements TranslatedText {
        MISSING;

        /**
         * @return the key of the text in its catalog
         */
        @Override
        public @NotNull String getTranslationKey() {
            return "sample.missing";
        }
    }

    @Test
    void get_should_follow_the_current_language() {
        AtomicReference<Locale> locale = new AtomicReference<>(Locale.ENGLISH);
        TextTable<SampleText> texts = new TextTable<>(CATALOG, SampleText.class, locale::get);

        Assertions.assertEquals("Back", texts.get(SampleText.BACK));

        locale.set(Locale.KOREAN);

        Assertions.assertEquals("\ub4a4\ub85c", texts.get(SampleText.BACK));
        Assertions.assertEquals(Locale.KOREAN, texts.getLocale());

        locale.set(Locale.ITALIAN);

        Assertions.assertEquals("Back", texts.get(SampleText.BACK));
    }

    @Test
    void format_should_fill_the_values_in_the_order_of_the_language() {
        Assertions.assertEquals("2 of 8 players", new TextTable<>(CATALOG, SampleText.class, Locale.ENGLISH).format(SampleText.PLAYERS, 2, 8));
        Assertions.assertEquals("8\uba85 \uc911 2\uba85", new TextTable<>(CATALOG, SampleText.class, Locale.KOREA).format(SampleText.PLAYERS, 2, 8));
    }

    @Test
    void get_all_should_keep_the_order() {
        TextTable<SampleText> texts = new TextTable<>(CATALOG, SampleText.class, Locale.ENGLISH);

        Assertions.assertEquals(List.of("{0} of {1} players", "Back"), texts.getAll(List.of(SampleText.PLAYERS, SampleText.BACK)));
        Assertions.assertSame(CATALOG, texts.getCatalog());
    }

    @Test
    void a_missing_text_should_fail_when_the_table_is_created() {
        Assertions.assertThrows(MissingResourceException.class, () -> new TextTable<>(CATALOG, MissingText.class, Locale.ENGLISH));
    }

    @Test
    void find_should_give_nothing_for_a_missing_key() {
        Assertions.assertEquals("\ub4a4\ub85c", CATALOG.find("sample.back", Locale.KOREAN));
        Assertions.assertEquals("Only here", CATALOG.find("sample.only_english", Locale.KOREAN));
        Assertions.assertNull(CATALOG.find("sample.missing", Locale.ENGLISH));
    }
}

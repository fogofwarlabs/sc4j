package org.fogofwarlabs.sc4j.launcher.ui;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests how {@link PromptViewUtils#escape} shows characters that are not visible or turn the direction of a name or path.
 */
final class PromptViewUtilsTest {
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', ignoreLeadingAndTrailingWhitespace = false, value = {
            "0x202E,\\u202E", "0x200B,\\u200B", "0x000A,\\u000A", "0x00A0,\\u00A0", "0x3164,\\u3164", "0xFE0F,\\uFE0F", "0xE000,\\uE000",
            "0xD800,\\uD800", "0xE0101,\\u{E0101}"
    })
    void escape_should_write_a_hidden_character_as_its_number(int codePoint, @NotNull String shown) {
        Assertions.assertEquals("a" + shown + "b", PromptViewUtils.escape("a" + Character.toString(codePoint) + "b"));
    }

    @ParameterizedTest
    @CsvSource({"C:\\Games\\My maps (2)", "스타크래프트", "星际争霸", "Überfall é"})
    void escape_should_keep_visible_text(@NotNull String text) {
        Assertions.assertEquals(text, PromptViewUtils.escape(text));
    }
}

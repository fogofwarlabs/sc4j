package org.fogofwarlabs.sc4j.manifest.validation;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Tests the localized messages of the problem codes and how a problem shows them.
 */
final class ProblemCodeTest {
    private static final @NotNull Pattern PLACEHOLDER = Pattern.compile("\\{\\d+}");

    private static @NotNull List<@NotNull String> listPlaceholders(@NotNull String text) {
        return PLACEHOLDER.matcher(text).results().map(MatchResult::group).sorted().toList();
    }

    @Test
    void every_code_has_a_message_in_english_korean_and_chinese_with_the_same_placeholders() {
        for (ProblemCode code : ProblemCode.values()) {
            Map<String, String> texts = code.getMessage().getTexts();
            List<String> placeholders = listPlaceholders(texts.get("en"));

            Assertions.assertEquals(Set.of("en", "ko", "zh"), texts.keySet(), code.getCode());

            for (String text : texts.values()) {
                Assertions.assertEquals(placeholders, listPlaceholders(text), code.getCode());
            }
        }
    }

    @Test
    void a_problem_shows_its_own_message_or_the_message_of_its_code_with_its_subject() {
        ValidationProblem missing = new ValidationProblem(ProblemCode.FIELD_MISSING, "settings[0].key", "The field is required.", null);
        ValidationProblem replay = new ValidationProblem(ProblemCode.VALUE_EXTENSION, "replay", "The file has no .sc4r extension.",
                                                         LocalizedText.of(Map.of("en", "Pick a replay.")));

        Assertions.assertEquals("Manifest field settings[0].key missing.", missing.getDisplayText("en"));
        Assertions.assertEquals("Pick a replay.", replay.getDisplayText("en"));
    }
}

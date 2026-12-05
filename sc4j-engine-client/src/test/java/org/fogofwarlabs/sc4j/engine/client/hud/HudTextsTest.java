package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.rules.requirement.MissingUnitResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests the engine HUD texts of a locale: every key has an English and a Korean text, another language reads English, and a refused verdict of
 * the game's rules reads as the line of its reason with the content's shown name filled in, or as the game's own text of a site refusal.
 */
final class HudTextsTest {
    private static final @NotNull ContentNames NAMES = type -> type.getId().getName();
    private static final @NotNull ResourceKind GOLD = new ResourceKind(ContentId.of("test", "gold"));
    private static final @NotNull CapacityKind SUPPLY = new CapacityKind(ContentId.of("test", "supply"));
    private static final @NotNull UnitType BARRACKS = new UnitType(ContentId.of("test", "barracks"));
    private static final @NotNull PlacementVerdict TOO_CLOSE = PlacementVerdict.ofRefusal("test:too-close");
    private static final @NotNull String TOO_CLOSE_TEXT = "Too close to the gold";

    @Test
    void every_text_has_an_english_and_a_korean_text() {
        HudTexts english = new HudTexts(Locale.ENGLISH);
        HudTexts korean = new HudTexts(Locale.KOREAN);

        for (HudText text : HudText.values()) {
            Assertions.assertFalse(english.get(text).isBlank(), text.getTranslationKey());
            Assertions.assertFalse(korean.get(text).isBlank(), text.getTranslationKey());
        }

        Assertions.assertEquals("hud.refusal_queue_full", HudText.REFUSAL_QUEUE_FULL.getTranslationKey());
        Assertions.assertEquals(Locale.KOREAN, korean.getLocale());
        Assertions.assertEquals(english.get(HudText.REPLAY_PAUSE), new HudTexts(Locale.GERMAN).get(HudText.REPLAY_PAUSE),
                                "English for other languages");
        Assertions.assertSame(english.get(HudText.REPLAY_PAUSE), english.get(HudText.REPLAY_PAUSE), "a text is read once");
    }

    @Test
    void describe_should_name_the_reason_of_a_refused_verdict() {
        HudTexts english = new HudTexts(Locale.ENGLISH);

        Assertions.assertEquals("Not enough gold", english.describe(ActionVerdict.ofMissingResource(GOLD), NAMES));
        Assertions.assertEquals("Not enough supply", english.describe(ActionVerdict.ofMissingCapacity(SUPPLY), NAMES));
        Assertions.assertEquals("Needs barracks", english.describe(ActionVerdict.ofRequirement(new MissingUnitResult(BARRACKS, 1)), NAMES));
        Assertions.assertEquals("Not available yet", english.describe(ActionVerdict.ofRequirement(StandardRequirementResult.MISSING_TECH), NAMES));
        Assertions.assertEquals("Queue is full", english.describe(ActionVerdict.QUEUE_FULL, NAMES));
        Assertions.assertEquals("Cannot build there", english.describe(ActionVerdict.ofSite(PlacementVerdict.BLOCKED), NAMES));
        Assertions.assertEquals("gold 부족", new HudTexts(Locale.KOREAN).describe(ActionVerdict.ofMissingResource(GOLD), NAMES));
        Assertions.assertEquals("Queue is full.", english.format(HudText.MESSAGE, english.describe(ActionVerdict.QUEUE_FULL, NAMES)));
    }

    @Test
    void describe_should_read_the_text_of_a_site_refusal_the_game_names() {
        HudTexts english = new HudTexts(Locale.ENGLISH);
        ContentNames names = new ContentNames() {
            @Override
            public @NotNull String getName(@NotNull ContentType type) {
                return type.getId().getName();
            }

            @Override
            public @Nullable String findSiteRefusalText(@NotNull PlacementVerdict refusal) {
                return refusal == TOO_CLOSE ? TOO_CLOSE_TEXT : null;
            }
        };

        Assertions.assertEquals(TOO_CLOSE_TEXT, english.describe(ActionVerdict.ofSite(TOO_CLOSE), names));
        Assertions.assertEquals("Cannot build there", english.describe(ActionVerdict.ofSite(PlacementVerdict.BLOCKED), names),
                                "a refusal the game does not name reads the HUD's text");
        Assertions.assertEquals("Cannot build there", english.describe(ActionVerdict.ofSite(TOO_CLOSE), NAMES), "names without refusal texts");
    }
}

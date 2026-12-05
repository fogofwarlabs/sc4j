package org.fogofwarlabs.sc4j.engine.client.hud;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests a shown HUD text: the same values give the text formatted before, other values a new text.
 */
final class ShownTextTest {
    private static final int ARMOR = 3;
    private static final int CARRIED = 7;

    @Test
    void format_should_keep_the_text_until_its_values_change() {
        HudTexts texts = new HudTexts(Locale.ENGLISH);
        ShownText armor = new ShownText(texts, HudText.SELECTION_ARMOR);
        ShownText carrying = new ShownText(texts, HudText.SELECTION_CARRYING);
        String shown = armor.format(ARMOR);

        Assertions.assertEquals(texts.format(HudText.SELECTION_ARMOR, ARMOR), shown);
        Assertions.assertSame(shown, armor.format(ARMOR), "the same value keeps the text");
        Assertions.assertEquals(texts.format(HudText.SELECTION_ARMOR, ARMOR + 1), armor.format(ARMOR + 1));

        String gold = carrying.formatValueFirst(CARRIED, "gold");

        Assertions.assertSame(gold, carrying.formatValueFirst(CARRIED, "gold"));
        Assertions.assertEquals(texts.format(HudText.SELECTION_CARRYING, CARRIED, "wood"), carrying.formatValueFirst(CARRIED, "wood"));
    }
}

package org.fogofwarlabs.sc4j.engine.client.text;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link TextCutUtils#cut} keeps a fitting line and ends a wider one in the cut mark.
 */
final class TextCutUtilsTest {
    private static final int CHARACTER_WIDTH = 5;

    @Test
    void cut_should_keep_a_fitting_line_and_end_a_wider_one_in_the_cut_mark() {
        Font font = new FixedFontFixture(CHARACTER_WIDTH, CHARACTER_WIDTH);
        StringBuilder fitting = new StringBuilder("Hearthstead");
        StringBuilder wide = new StringBuilder("Gathering Gold Mine");
        StringBuilder narrow = new StringBuilder("Gold");

        TextCutUtils.cut(font, fitting, fitting.length() * CHARACTER_WIDTH);
        TextCutUtils.cut(font, wide, 10 * CHARACTER_WIDTH);
        TextCutUtils.cut(font, narrow, CHARACTER_WIDTH);

        Assertions.assertEquals("Hearthstead", fitting.toString());
        Assertions.assertEquals("Gatheri" + TextCutUtils.CUT_MARK, wide.toString(), "the cut line fills its width");
        Assertions.assertEquals(TextCutUtils.CUT_MARK, narrow.toString(), "a room narrower than the mark keeps the mark alone");
    }
}

package org.fogofwarlabs.sc4j.engine.client.host;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a text composition holds its clause and cursor inside its text.
 */
final class TextCompositionTest {
    @Test
    void text_composition_holds_its_clause_and_cursor_inside_the_text() {
        TextComposition composition = new TextComposition("abc", 1, 2, 3);

        Assertions.assertEquals("abc", composition.getText());
        Assertions.assertEquals(1, composition.getClauseStart());
        Assertions.assertEquals(2, composition.getClauseEnd());
        Assertions.assertEquals(3, composition.getCursor());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new TextComposition("abc", 2, 1, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new TextComposition("abc", 0, 0, 4));
    }
}

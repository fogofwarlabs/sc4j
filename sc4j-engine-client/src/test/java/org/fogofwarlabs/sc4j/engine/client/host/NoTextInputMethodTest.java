package org.fogofwarlabs.sc4j.engine.client.host;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the input method of a platform without one never enables text input.
 */
final class NoTextInputMethodTest {
    @Test
    void no_input_method_never_enables_text_input() {
        NoTextInputMethod method = new NoTextInputMethod();

        method.setListener(null);
        method.setEnabled(true);
        method.cancelComposition();

        Assertions.assertFalse(method.isEnabled());
        Assertions.assertNull(method.findCompositionLocale());
    }
}

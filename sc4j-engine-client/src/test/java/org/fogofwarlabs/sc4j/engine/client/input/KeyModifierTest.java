package org.fogofwarlabs.sc4j.engine.client.input;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the names of the key modifiers.
 */
final class KeyModifierTest {
    @Test
    void find_of_name_should_accept_the_constants_in_either_case_and_ctrl() {
        for (KeyModifier modifier : KeyModifier.values()) {
            Assertions.assertEquals(modifier, KeyModifier.findOfName(modifier.name()), modifier::name);
        }

        Assertions.assertEquals(KeyModifier.SHIFT, KeyModifier.findOfName("shift"));
        Assertions.assertEquals(KeyModifier.CONTROL, KeyModifier.findOfName("control"));
        Assertions.assertEquals(KeyModifier.CONTROL, KeyModifier.findOfName("Ctrl"));
        Assertions.assertNull(KeyModifier.findOfName(""));
        Assertions.assertNull(KeyModifier.findOfName("meta"));
    }
}

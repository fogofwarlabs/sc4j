package org.fogofwarlabs.sc4j.engine.client.ui.model;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that {@link WindowClipboard} holds nothing without a window.
 */
final class WindowClipboardTest {
    @Test
    void window_clipboard_holds_nothing_without_a_window() {
        WindowClipboard clipboard = new WindowClipboard(() -> null);

        clipboard.write("kept nowhere");

        Assertions.assertNull(clipboard.read());
    }
}

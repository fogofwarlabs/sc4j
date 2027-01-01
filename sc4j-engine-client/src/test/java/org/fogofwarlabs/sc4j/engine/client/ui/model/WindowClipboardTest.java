package org.fogofwarlabs.sc4j.engine.client.ui.model;

import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessClientHost;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that {@link WindowClipboard} reads and writes the clipboard of its window, and holds nothing without a window.
 */
final class WindowClipboardTest {
    private static final @NotNull String TITLE = "clipboard test";
    private static final int WIDTH = 8;
    private static final int HEIGHT = 6;

    private static final int MAXIMUM_LENGTH = 5;

    @Test
    void window_clipboard_holds_nothing_without_a_window() {
        WindowClipboard clipboard = new WindowClipboard(() -> null);

        clipboard.write("kept nowhere");

        Assertions.assertNull(clipboard.read());
    }

    @Test
    void text_editing_cuts_and_pastes_through_the_clipboard_of_the_window() {
        try (HeadlessClientHost host = new HeadlessPlatform().createHost()) {
            HostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());
            WindowClipboard clipboard = new WindowClipboard(() -> window);
            TextEditModel model = new TextEditModel("", MAXIMUM_LENGTH, "");

            window.setClipboardText("ab\ncdefg");

            Assertions.assertEquals("ab\ncdefg", clipboard.read());
            Assertions.assertTrue(model.apply(TextEditOperation.PASTE, clipboard));
            Assertions.assertEquals("abcde", model.getText(), "a paste leaves control characters out and keeps the maximum length");

            model.apply(TextEditOperation.SELECT_ALL, clipboard);
            model.apply(TextEditOperation.CUT, clipboard);

            Assertions.assertEquals("abcde", window.findClipboardText());
            Assertions.assertEquals("", model.getText());

            model.apply(TextEditOperation.PASTE, clipboard);

            Assertions.assertEquals("abcde", model.getText());
        }
    }
}

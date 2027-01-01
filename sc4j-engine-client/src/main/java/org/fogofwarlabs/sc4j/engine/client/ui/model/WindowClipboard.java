package org.fogofwarlabs.sc4j.engine.client.ui.model;

import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Reads and writes the system clipboard of a client window ({@link HostWindow#findClipboardText}) on the window's thread. Without a window it
 * reads {@code null} and ignores writes.
 */
public final class WindowClipboard implements TextClipboard {
    private final @NotNull Supplier<@Nullable HostWindow> window;

    /**
     * Creates a {@link WindowClipboard} instance.
     *
     * @param window the supplier of the client window, or of {@code null} while no window exists
     */
    public WindowClipboard(@NotNull Supplier<@Nullable HostWindow> window) {
        this.window = window;
    }

    /**
     * Reads the clipboard text.
     *
     * @return the clipboard text, or {@code null} if it holds none
     */
    @Override
    public @Nullable String read() {
        HostWindow current = this.window.get();

        return current == null ? null : current.findClipboardText();
    }

    /**
     * Replaces the clipboard text.
     *
     * @param text the text
     */
    @Override
    public void write(@NotNull String text) {
        HostWindow current = this.window.get();

        if (current != null) {
            current.setClipboardText(text);
        }
    }
}

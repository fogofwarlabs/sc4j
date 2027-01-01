package org.fogofwarlabs.sc4j.engine.client.ui.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds a clipboard text in memory.
 */
public final class TextClipboardFixture implements TextClipboard {
    private @Nullable String text;

    /**
     * Creates a {@link TextClipboardFixture} instance.
     *
     * @param text the first text, or {@code null} for none
     */
    public TextClipboardFixture(@Nullable String text) {
        this.text = text;
    }

    /**
     * Reads the clipboard text.
     *
     * @return the clipboard text, or {@code null} if it holds none
     */
    @Override
    public @Nullable String read() {
        return this.text;
    }

    /**
     * Replaces the clipboard text.
     *
     * @param text the text
     */
    @Override
    public void write(@NotNull String text) {
        this.text = text;
    }
}

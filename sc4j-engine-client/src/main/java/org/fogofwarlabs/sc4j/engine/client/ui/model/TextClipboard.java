package org.fogofwarlabs.sc4j.engine.client.ui.model;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the clipboard text of {@link TextEditOperation#CUT}, {@link TextEditOperation#COPY} and {@link TextEditOperation#PASTE}.
 */
public interface TextClipboard {
    /**
     * Reads the clipboard text.
     *
     * @return the clipboard text, or {@code null} if it holds none
     */
    @Nullable String read();

    /**
     * Replaces the clipboard text.
     *
     * @param text the text
     */
    void write(@NotNull String text);
}

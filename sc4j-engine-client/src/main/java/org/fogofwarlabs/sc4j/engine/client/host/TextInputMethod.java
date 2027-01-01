package org.fogofwarlabs.sc4j.engine.client.host;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Connects a {@link HostWindow} to the platform's input method (IME), which composes text from several key strokes.
 * <p>
 * While text input is enabled, the composition and the composed result go to a {@link TextCompositionListener} instead of a composition
 * window of the platform. While it is disabled, the input method is detached from the window and keys arrive as plain keys.
 * It is used on the thread that owns the window.
 */
public interface TextInputMethod {
    /**
     * @return {@code true} if text input is enabled (the input method is attached to the window), {@code false} otherwise
     */
    boolean isEnabled();

    /**
     * Enables or disables text input by attaching the input method to the window or detaching it; a change the platform refuses leaves the
     * state as it was.
     *
     * @param enabled whether text input is enabled
     */
    void setEnabled(boolean enabled);

    /**
     * Sets the receiver of the composition events.
     *
     * @param listener the receiver, or {@code null} to drop the events
     */
    void setListener(@Nullable TextCompositionListener listener);

    /**
     * Returns the language the input method composes text in: the locale of the window's keyboard layout while text input is enabled and the
     * input method converts to the language's own characters.
     *
     * @return the locale, or {@code null} while text input is disabled, in alphanumeric mode or without input method
     */
    @Nullable Locale findCompositionLocale();


    /**
     * Cancels the composition in progress.
     */
    void cancelComposition();
}

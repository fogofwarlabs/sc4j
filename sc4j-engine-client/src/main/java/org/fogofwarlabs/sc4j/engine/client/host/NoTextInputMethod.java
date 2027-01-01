package org.fogofwarlabs.sc4j.engine.client.host;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Serves a window without a platform input method: text input is never enabled and no composition events come.
 */
public final class NoTextInputMethod implements TextInputMethod {
    /**
     * Creates a {@link NoTextInputMethod} instance.
     */
    public NoTextInputMethod() {
    }

    /**
     * @return {@code true} if text input is enabled (the input method is attached to the window), {@code false} otherwise; always {@code false}
     */
    @Override
    public boolean isEnabled() {
        return false;
    }

    /**
     * Enables or disables text input by attaching the input method to the window or detaching it; a change the platform refuses leaves the
     * state as it was.
     * <p>
     * Without input method nothing changes.
     *
     * @param enabled whether text input is enabled
     */
    @Override
    public void setEnabled(boolean enabled) {
    }

    /**
     * Sets the receiver of the composition events.
     * <p>
     * Without input method no events come.
     *
     * @param listener the receiver, or {@code null} to drop the events
     */
    @Override
    public void setListener(@Nullable TextCompositionListener listener) {
    }

    /**
     * Returns the language the input method composes text in.
     *
     * @return {@code null}: no input method composes text
     */
    @Override
    public @Nullable Locale findCompositionLocale() {
        return null;
    }


    /**
     * Cancels the composition in progress.
     * <p>
     * Without input method there is none.
     */
    @Override
    public void cancelComposition() {
    }
}

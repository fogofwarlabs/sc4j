package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.host.TextCompositionListener;
import org.fogofwarlabs.sc4j.engine.client.host.TextInputMethod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Serves the input method of a {@link HeadlessHostWindow}: it keeps whether text input is enabled, counts the cancelled compositions and sends
 * composition events ({@link #compose}, {@link #commit}, {@link #cancel}) to the listener while text input is enabled.
 */
public final class HeadlessTextInputMethod implements TextInputMethod {
    private @Nullable TextCompositionListener listener;
    private @Nullable Locale compositionLocale;

    private boolean enabled;
    private int cancelCount;

    /**
     * Creates a {@link HeadlessTextInputMethod} instance with text input disabled.
     */
    public HeadlessTextInputMethod() {
        this.listener          = null;
        this.compositionLocale = null;

        this.enabled     = false;
        this.cancelCount = 0;
    }

    /**
     * @return {@code true} if text input is enabled (the input method is attached to the window), {@code false} otherwise
     */
    @Override
    public boolean isEnabled() {
        return this.enabled;
    }

    /**
     * Enables or disables text input by attaching the input method to the window or detaching it; a change the platform refuses leaves the
     * state as it was.
     *
     * @param enabled whether text input is enabled
     */
    @Override
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Sets the receiver of the composition events.
     *
     * @param listener the receiver, or {@code null} to drop the events
     */
    @Override
    public void setListener(@Nullable TextCompositionListener listener) {
        this.listener = listener;
    }

    /**
     * Returns the language the input method composes text in.
     *
     * @return the locale set with {@link #setCompositionLocale} while text input is enabled, or {@code null}
     */
    @Override
    public @Nullable Locale findCompositionLocale() {
        return this.enabled ? this.compositionLocale : null;
    }

    /**
     * Sets the language the input method composes text in while text input is enabled.
     *
     * @param compositionLocale the locale, or {@code null} for alphanumeric mode
     */
    public void setCompositionLocale(@Nullable Locale compositionLocale) {
        this.compositionLocale = compositionLocale;
    }

    /**
     * @return the number of compositions cancelled with {@link #cancelComposition}
     */
    public int getCancelCount() {
        return this.cancelCount;
    }


    /**
     * Cancels the composition in progress.
     * <p>
     * Counts the cancelled composition.
     */
    @Override
    public void cancelComposition() {
        this.cancelCount++;
    }

    /**
     * Sends a changed composition to the listener while text input is enabled.
     *
     * @param composition the composition; an empty text ends it
     * @return {@code true} if a listener received it, {@code false} if text input is disabled or no listener is set
     */
    public boolean compose(@NotNull TextComposition composition) {
        TextCompositionListener receiver = this.findReceiver();

        if (receiver == null) {
            return false;
        }

        receiver.onCompositionChanged(composition);

        return true;
    }

    /**
     * Sends composed text that is final to the listener while text input is enabled.
     *
     * @param text the result text, possibly empty
     * @return {@code true} if a listener received it, {@code false} if text input is disabled or no listener is set
     */
    public boolean commit(@NotNull String text) {
        TextCompositionListener receiver = this.findReceiver();

        if (receiver == null) {
            return false;
        }

        receiver.onCompositionCommitted(text);

        return true;
    }

    /**
     * Sends the end of a composition without text to the listener while text input is enabled.
     *
     * @return {@code true} if a listener received it, {@code false} if text input is disabled or no listener is set
     */
    public boolean cancel() {
        TextCompositionListener receiver = this.findReceiver();

        if (receiver == null) {
            return false;
        }

        receiver.onCompositionCancelled();

        return true;
    }

    private @Nullable TextCompositionListener findReceiver() {
        return this.enabled ? this.listener : null;
    }
}

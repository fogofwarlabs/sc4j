package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.host.TextCompositionListener;
import org.fogofwarlabs.sc4j.engine.client.host.TextInputMethod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Serves the input method of a {@link HeadlessHostWindow}: it keeps whether text input is enabled and counts the cancelled compositions, and a
 * test composes text through it as a user would ({@link #compose}, {@link #commit}, {@link #cancel}). The composition events reach the listener
 * only while text input is enabled, as a platform's input method sends none while it is detached from the window.
 */
public final class HeadlessTextInputMethod implements TextInputMethod {
    private @Nullable TextCompositionListener listener;
    private @Nullable Locale compositionLocale;

    private boolean enabled;
    private int cancelCount;

    /**
     * Creates a {@link HeadlessTextInputMethod} instance with text input disabled, without listener and without composition language.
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
     * Enables or disables text input: attaches the input method to the window or detaches it.
     *
     * @param enabled whether an edit control takes text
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
    public @Nullable Locale getCompositionLocale() {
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
     * Cancels the composition in progress: the count of cancelled compositions grows by one.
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

        receiver.onCompositionCanceled();

        return true;
    }

    private @Nullable TextCompositionListener findReceiver() {
        return this.enabled ? this.listener : null;
    }
}

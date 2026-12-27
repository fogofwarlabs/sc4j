package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Holds the locale of the texts of a {@link ChannelChat}, shared by its parts so that a change reaches every text the chat writes from then on.
 */
final class ChatLanguage {
    private @NotNull Locale locale;

    /**
     * Creates a {@link ChatLanguage} instance.
     *
     * @param locale the locale of the texts
     */
    ChatLanguage(@NotNull Locale locale) {
        this.locale = locale;
    }

    /**
     * @return the locale of the texts
     */
    @NotNull Locale getLocale() {
        return this.locale;
    }

    /**
     * Changes the locale of the texts written from now on.
     *
     * @param locale the locale
     */
    void setLocale(@NotNull Locale locale) {
        this.locale = locale;
    }
}

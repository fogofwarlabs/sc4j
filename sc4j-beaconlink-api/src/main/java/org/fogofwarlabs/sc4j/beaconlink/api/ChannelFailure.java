package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Lists why a {@link ParticipantChannel} closed without its owner closing it. The client shows its text ({@link #get}) or its translation
 * key ({@link #getTranslationKey()}).
 */
public enum ChannelFailure implements TranslatedText {
    /**
     * No node of the session holds a registration of the participant.
     */
    PEER_NOT_FOUND,
    /**
     * The participant did not answer the channel request in time.
     */
    NO_ANSWER,
    /**
     * The two participants found no path between them.
     */
    PAIR_CANNOT_CONNECT,
    /**
     * Nothing came from the participant on the channel's path for too long.
     */
    CONNECTION_LOST,
    /**
     * The participant closed the channel.
     */
    CLOSED_BY_PEER,
    /**
     * The room's host does not hold the room (any more).
     */
    ROOM_NOT_FOUND,
    /**
     * The room's host refused the join ({@link ParticipantChannel#getJoinRefusal()}).
     */
    JOIN_REFUSED;


    /**
     * The prefix of the translation keys.
     */
    private static final @NotNull String KEY_PREFIX = "net.channel_failure.";
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.beaconlink.api.beaconlink",
                                                                        ChannelFailure.class.getClassLoader());


    private final @NotNull String translationKey;

    ChannelFailure() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the failure's text in the Beacon.Link catalog of this package, {@code net.channel_failure.} and the lowercase name
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }


    /**
     * Returns the failure's text in a locale from the Beacon.Link catalog of this package ({@code beaconlink.properties}).
     *
     * @param locale the locale of the text
     * @return the text of the locale's language, the English text for a language the catalog does not have
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String get(@NotNull Locale locale) {
        return CATALOG.get(this, locale);
    }
}

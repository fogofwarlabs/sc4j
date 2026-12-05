package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Lists why Beacon.Link, a room publication or a room search failed. The client shows its text ({@link #get}) or its translation key
 * ({@link #getTranslationKey()}).
 */
public enum LinkFailure implements TranslatedText {
    /**
     * The run names no seed and no node was learned earlier.
     */
    NO_NODES_CONFIGURED,
    /**
     * No node registered the session: every node either did not answer or could not be resolved.
     */
    NO_NODE_ANSWERED,
    /**
     * Every node that answered refused the session: it was full or answered with another key than the pinned one.
     */
    ALL_NODES_REFUSED,
    /**
     * Every node that answered refused the session, and one of them because it holds the most live connections of the account it allows.
     */
    TOO_MANY_CONNECTIONS,
    /**
     * Another connection of the account signed out everywhere else after this session started; the session ended and registers nowhere.
     */
    SIGNED_OUT,
    /**
     * Every registered node refused the room's advertisement.
     */
    ROOM_REFUSED;


    /**
     * The prefix of the translation keys.
     */
    private static final @NotNull String KEY_PREFIX = "net.link_failure.";
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.beaconlink.api.beaconlink",
                                                                        LinkFailure.class.getClassLoader());


    private final @NotNull String translationKey;

    LinkFailure() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the failure's text in the Beacon.Link catalog of this package, {@code net.link_failure.} and the lowercase name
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

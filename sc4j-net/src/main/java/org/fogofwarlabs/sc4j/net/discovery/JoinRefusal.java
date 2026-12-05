package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Names why the host of a room refused a joiner (the join check of the engine's lobby, or the room check of a Beacon.Link host): another lobby
 * protocol, a session identity that differs (by its first differing part, {@link SessionIdentityMismatch}), a full room, a started game or a
 * wrong password of a private room. The code is the reason's byte on the wire; the client shows the reason's text ({@link #get}) or its
 * translation key ({@link #getTranslationKey()}).
 */
public enum JoinRefusal implements TranslatedText {
    /**
     * The joiner speaks another lobby protocol version or sent an unreadable greeting.
     */
    PROTOCOL_VERSION(1),
    /**
     * The joiner runs another engine API version.
     */
    ENGINE_VERSION(2),
    /**
     * The joiner runs another mod.
     */
    MOD_ID(3),
    /**
     * The joiner runs another version of the mod.
     */
    MOD_VERSION(4),
    /**
     * The joiner's mod jar has other contents.
     */
    MOD_CONTENT(5),
    /**
     * The joiner's mod added other identity data, for example another version of external game data.
     */
    IDENTITY_DATA(6),
    /**
     * The room has no free place.
     */
    ROOM_FULL(7),
    /**
     * The room's game already started.
     */
    GAME_STARTED(8),
    /**
     * The joiner did not prove the private room's password.
     */
    WRONG_PASSWORD(9);

    /**
     * The prefix of the translation keys.
     */
    private static final @NotNull String KEY_PREFIX = "net.join_refusal.";
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.net.discovery.net",
                                                                        JoinRefusal.class.getClassLoader());

    /**
     * Returns the refusal of a session identity mismatch.
     *
     * @param mismatch the first differing part of the identities
     * @return the refusal
     */
    public static @NotNull JoinRefusal of(@NotNull SessionIdentityMismatch mismatch) {
        return switch (mismatch) {
            case ENGINE_VERSION -> ENGINE_VERSION;
            case MOD_ID -> MOD_ID;
            case MOD_VERSION -> MOD_VERSION;
            case MOD_CONTENT -> MOD_CONTENT;
            case IDENTITY_DATA -> IDENTITY_DATA;
        };
    }

    /**
     * Finds the refusal of a wire code.
     *
     * @param code the code
     * @return the refusal, or {@code null} if no refusal has the code
     */
    public static @Nullable JoinRefusal find(int code) {
        for (JoinRefusal refusal : values()) {
            if (refusal.code == code) {
                return refusal;
            }
        }

        return null;
    }


    private final int code;
    private final @NotNull String translationKey;

    JoinRefusal(int code) {
        this.code           = code;
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the reason's byte on the wire
     */
    public int getCode() {
        return this.code;
    }

    /**
     * @return the key of the reason's text in the network catalog of this package, {@code net.join_refusal.} and the lowercase name
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }


    /**
     * Returns the reason's text in a locale from the network catalog of this package ({@code net.properties}).
     *
     * @param locale the locale of the text
     * @return the text of the locale's language, the English text for a language the catalog does not have
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String get(@NotNull Locale locale) {
        return CATALOG.get(this, locale);
    }
}

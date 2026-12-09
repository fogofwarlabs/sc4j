package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Names why a {@link LobbyGuest} ended for a joiner before the start ({@link LobbyFailure}). Its text is in the lobby catalog of this package
 * ({@code lobby.properties} in English, one file per other language: Korean, Simplified Chinese), which {@link LobbyFailure#describe} reads.
 */
public enum LobbyFailureKind implements TranslatedText {
    /**
     * The host refused the join ({@link LobbyFailure#getRefusal()}).
     */
    REFUSED,
    /**
     * The host could not be reached, or it never answered.
     */
    HOST_UNREACHABLE,
    /**
     * Another member of the room stayed unreachable ({@link LobbyFailure#getMemberName()}); the later member of a pair that cannot connect
     * leaves.
     */
    MEMBER_UNREACHABLE,
    /**
     * The connection to the host ended after the join: the host closed the room, stopped answering or announced the room without this member.
     */
    CONNECTION_LOST,
    /**
     * The host removed this member from the room.
     */
    KICKED;

    /**
     * The lobby catalog of this package.
     */
    static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.engine.net.lobby.lobby",
                                                                LobbyFailureKind.class.getClassLoader());
    private static final @NotNull String KEY_PREFIX = "net.lobby_failure.";

    private final @NotNull String translationKey;

    LobbyFailureKind() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the kind's text in the lobby catalog, {@code net.lobby_failure.} and the lowercase name; the text of {@link #MEMBER_UNREACHABLE} takes the member's name as its {@code {0}}
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }
}

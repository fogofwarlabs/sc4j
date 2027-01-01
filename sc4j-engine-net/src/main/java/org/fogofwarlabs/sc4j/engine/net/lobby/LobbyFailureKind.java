package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Names why a {@link LobbyGuest} ended before the start ({@link LobbyFailure}). Its text is in the lobby catalog of this package
 * ({@code lobby.properties} and one file per other language), which {@link LobbyFailure#describe} reads.
 */
public enum LobbyFailureKind implements TranslatedText {
    /**
     * The host or the network refused the join ({@link LobbyFailure#findRefusal()}).
     */
    REFUSED,
    /**
     * The host could not be reached, or it never answered.
     */
    HOST_UNREACHABLE,
    /**
     * Another member of the room stayed unreachable ({@link LobbyFailure#findMemberName()}). Of a pair that cannot connect, the later member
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
     * Returns the key of the text in its catalog. The text of {@link #MEMBER_UNREACHABLE} takes the member's name as its {@code {0}}.
     *
     * @return the key of the text in the lobby catalog: {@code net.lobby_failure.} and the lowercase name
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }
}

package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Holds why a {@link LobbyGuest} ended for a joiner before the start, as values the client formats or describes in a language
 * ({@link #describe}): the kind, the host's refusal with the identity the host runs, or the name of a member that could not be reached.
 */
public final class LobbyFailure {
    private static final @NotNull String HOST_IDENTITY_KEY = "net.lobby_failure.host_identity";

    private final @NotNull LobbyFailureKind kind;

    private final @Nullable JoinRefusal refusal;
    private final @Nullable SessionIdentity hostIdentity;

    private final @Nullable String memberName;

    /**
     * Creates a {@link LobbyFailure} instance.
     *
     * @param kind         why the lobby ended
     * @param refusal      the host's refusal of a refused join, or {@code null}
     * @param hostIdentity the session identity the refusing host runs, or {@code null} if it did not tell it
     * @param memberName   the name of the member that could not be reached, or {@code null}
     */
    public LobbyFailure(@NotNull LobbyFailureKind kind,
                        @Nullable JoinRefusal refusal, @Nullable SessionIdentity hostIdentity,
                        @Nullable String memberName) {
        this.kind = kind;

        this.refusal      = refusal;
        this.hostIdentity = hostIdentity;

        this.memberName = memberName;
    }

    /**
     * @return why the lobby ended
     */
    public @NotNull LobbyFailureKind getKind() {
        return this.kind;
    }

    /**
     * @return the host's refusal of a refused join, or {@code null}
     */
    public @Nullable JoinRefusal getRefusal() {
        return this.refusal;
    }

    /**
     * @return the session identity the refusing host runs, or {@code null} if it did not tell it
     */
    public @Nullable SessionIdentity getHostIdentity() {
        return this.hostIdentity;
    }

    /**
     * @return the name of the member that could not be reached, or {@code null}
     */
    public @Nullable String getMemberName() {
        return this.memberName;
    }


    /**
     * Describes the failure in a locale: the refusal's text for a refused join ({@link JoinRefusal#get}), else the kind's text with the
     * member's name, followed by the session identity the refusing host runs when it told it.
     *
     * @param locale the locale of the text
     * @return the text of the locale's language, the English text for a language the catalogs do not have
     * @throws MissingResourceException if a catalog lacks a text
     */
    public @NotNull String describe(@NotNull Locale locale) {
        JoinRefusal shownRefusal = this.refusal;
        SessionIdentity shownIdentity = this.hostIdentity;
        String text = this.kind == LobbyFailureKind.REFUSED && shownRefusal != null
                      ? shownRefusal.get(locale)
                      : LobbyFailureKind.CATALOG.format(this.kind, locale, this.memberName);

        if (shownIdentity == null) {
            return text;
        }

        return LobbyFailureKind.CATALOG.format(HOST_IDENTITY_KEY, locale, text, shownIdentity.describe());
    }


    /**
     * @return the failure's values, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "LobbyFailure[" + this.kind + (this.refusal == null ? "" : ", " + this.refusal) +
               (this.hostIdentity == null ? "" : ", host " + this.hostIdentity.describe()) +
               (this.memberName == null ? "" : ", " + this.memberName) + "]";
    }
}

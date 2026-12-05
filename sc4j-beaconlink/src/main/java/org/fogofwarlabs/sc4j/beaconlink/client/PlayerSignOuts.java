package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.SignOutRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Holds the sign-outs a client's community part knows: the one its own player signed to end the account's other connections, and the newest
 * one of every player it took in a player topic (its own or a friend's, its own sign-out included) with the connections that sign-out ended.
 * A presence of an ended connection stays dropped while the sign-out lives, a newer one too, such as the presence the ended connection sends
 * when it leaves; so neither the friends nor the account's kept connection wait for those presences to expire.
 */
final class PlayerSignOuts {
    /**
     * The lifetime of a sign-out: shorter than the longest a node takes (300 s), longer than half a registration (a connection that missed
     * the sign-out is refused at its next registration refresh).
     */
    private static final long SIGN_OUT_LIFETIME_MILLIS = 240_000L;
    private static final long MILLIS_PER_SECOND = 1000L;

    /**
     * Holds the newest sign-out of a player the session took and the connections of the player it ended: every connection but the kept one
     * whose presence is not newer than the sign-out (its sequence, a second, at most the second of the sign-out's timestamp).
     */
    private static final class PlayerSignOut {
        private final @NotNull SignOutRecord record;
        private final @NotNull Set<@NotNull Long> endedConnections;

        private PlayerSignOut(@NotNull SignOutRecord record, @Nullable PlayerSignOut previous) {
            this.record           = record;
            this.endedConnections = new HashSet<>();

            if (previous != null) {
                this.endedConnections.addAll(previous.endedConnections);
                this.endedConnections.remove(record.getKeptConnection());
            }
        }

        /**
         * Checks whether the sign-out ends the connection of a presence of its player; a presence not newer than the sign-out marks its
         * connection ended.
         */
        private boolean ends(@NotNull PresenceRecord presence) {
            long connection = presence.getConnection();

            if (connection == this.record.getKeptConnection()) {
                return false;
            }

            if (presence.getSequence() <= this.record.getTimestampMillis() / MILLIS_PER_SECOND) {
                this.endedConnections.add(connection);

                return true;
            }

            return this.endedConnections.contains(connection);
        }
    }


    private final @NotNull BeaconLinkClient client;

    private final @NotNull Map<@NotNull IdentityKey, @NotNull PlayerSignOut> signOuts;
    private @Nullable SignOutRecord own;

    /**
     * Creates a {@link PlayerSignOuts} instance without sign-outs.
     *
     * @param client the client
     */
    PlayerSignOuts(@NotNull BeaconLinkClient client) {
        this.client = client;

        this.signOuts = new HashMap<>();
        this.own      = null;
    }

    /**
     * @return the sign-out this session's player signed, or {@code null} if it signed none
     */
    @Nullable SignOutRecord getOwn() {
        return this.own;
    }

    /**
     * Checks whether a live sign-out the session took ends the connection of a presence; this session's own connection is never ended here
     * (a sign-out that ends it ends the session).
     *
     * @param presence  the presence
     * @param nowMillis the protocol clock time
     * @return {@code true} if the presence's connection is ended, {@code false} otherwise
     */
    boolean isEnded(@NotNull PresenceRecord presence, long nowMillis) {
        PlayerSignOut known = this.signOuts.get(presence.getAuthor());

        return known != null && known.record.getExpiryMillis() > nowMillis &&
               !(presence.getConnection() == this.client.getConnection() && presence.getAuthor().equals(this.client.getKey())) &&
               known.ends(presence);
    }


    /**
     * Signs a sign-out naming this connection, dated now, as the session's own sign-out.
     *
     * @param nowMillis the protocol clock time
     * @return the signed sign-out
     */
    @NotNull SignOutRecord signOwn(long nowMillis) {
        SignOutRecord previous = this.own;
        long sequence = Math.min(SignOutRecord.MAXIMUM_SEQUENCE,
                                 Math.max(previous == null ? 0L : previous.getSequence() + 1L, nowMillis / MILLIS_PER_SECOND));
        SignOutRecord signed = SignOutRecord.sign(this.client.getKeyPair(), this.client.getConnection(), sequence, nowMillis,
                                                  nowMillis + SIGN_OUT_LIFETIME_MILLIS);

        this.own = signed;

        return signed;
    }

    /**
     * Takes a sign-out of a player whose topic the session follows, if it is the player's newest.
     *
     * @param record the sign-out
     * @return {@code true} if the sign-out is the player's newest, so that the presences of the connections it ends are dropped, {@code false} otherwise
     */
    boolean take(@NotNull SignOutRecord record) {
        PlayerSignOut known = this.signOuts.get(record.getAuthor());

        if (known != null && known.record.getSequence() >= record.getSequence()) {
            return false;
        }

        this.signOuts.put(record.getAuthor(), new PlayerSignOut(record, known));

        return true;
    }

    /**
     * Drops the expired sign-outs the session took.
     *
     * @param nowMillis the protocol clock time
     */
    void removeExpired(long nowMillis) {
        this.signOuts.values().removeIf(known -> known.record.getExpiryMillis() <= nowMillis);
    }
}

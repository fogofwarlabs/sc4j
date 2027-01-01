package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.net.LatencyEstimate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds a room a search found ({@link RoomSearch}): its host's address on the network, the room number the host chose (a host may hold
 * several rooms), its description and the estimated round trip time to the host. It also holds the session identity the room runs when the
 * network names it, and for a private room the key a guest proves the password with when the network checks the password itself. A room of
 * another version or content of the mod holds the refusal its host gives this machine. A room can be joined while it runs this machine's
 * session identity, has a free place and its game has not started ({@link #isJoinable()}).
 *
 * @param <A> the type of the network's addresses
 */
public final class FoundRoom<A> {
    private final @NotNull A host;
    private final long number;
    private final @NotNull RoomDescription description;

    private final @Nullable SessionIdentity identity;
    private final byte @Nullable [] joinKey;
    private final @Nullable JoinRefusal joinRefusal;

    private final @NotNull LatencyEstimate latency;

    /**
     * Creates a {@link FoundRoom} instance of a room this machine can join, without identity, join key and latency estimate.
     *
     * @param host        the host's address
     * @param number      the room number the host chose
     * @param description the room's description
     */
    public FoundRoom(@NotNull A host, long number, @NotNull RoomDescription description) {
        this(host, number, description, null, null, null, LatencyEstimate.UNKNOWN);
    }

    /**
     * Creates a {@link FoundRoom} instance without identity and join key.
     *
     * @param host        the host's address
     * @param number      the room number the host chose
     * @param description the room's description
     * @param joinRefusal the refusal the host gives this machine (its session identity differs from the room's), or {@code null} if this machine can join
     * @param latency     the estimated round trip time to the host
     */
    public FoundRoom(@NotNull A host, long number, @NotNull RoomDescription description,
                     @Nullable JoinRefusal joinRefusal, @NotNull LatencyEstimate latency) {
        this(host, number, description, null, null, joinRefusal, latency);
    }

    /**
     * Creates a {@link FoundRoom} instance.
     *
     * @param host        the host's address
     * @param number      the room number the host chose
     * @param description the room's description
     * @param identity    the session identity the room runs, or {@code null} if the network does not name it
     * @param joinKey     the key a guest proves the private room's password with, copied, or {@code null}
     * @param joinRefusal the refusal the host gives this machine (its session identity differs from the room's), or {@code null} if this machine can join
     * @param latency     the estimated round trip time to the host
     */
    public FoundRoom(@NotNull A host, long number, @NotNull RoomDescription description,
                     @Nullable SessionIdentity identity, byte @Nullable [] joinKey,
                     @Nullable JoinRefusal joinRefusal, @NotNull LatencyEstimate latency) {
        this.host        = host;
        this.number      = number;
        this.description = description;

        this.identity    = identity;
        this.joinKey     = joinKey == null ? null : joinKey.clone();
        this.joinRefusal = joinRefusal;

        this.latency = latency;
    }

    /**
     * @return the host's address on the network, where the room's lobby is reached
     */
    public @NotNull A getHost() {
        return this.host;
    }

    /**
     * @return the room number the host chose
     */
    public long getNumber() {
        return this.number;
    }

    /**
     * @return the room's description
     */
    public @NotNull RoomDescription getDescription() {
        return this.description;
    }

    /**
     * @return the session identity the room runs, or {@code null} if the network does not name it
     */
    public @Nullable SessionIdentity findIdentity() {
        return this.identity;
    }

    /**
     * @return {@code true} if joining the room takes its password, {@code false} otherwise
     */
    public boolean isPrivate() {
        return this.description.isPrivate() || this.joinKey != null;
    }

    /**
     * @return a copy of the key a guest proves the private room's password with, or {@code null} if the network checks no proof of it
     */
    public byte @Nullable [] findJoinKey() {
        return this.joinKey == null ? null : this.joinKey.clone();
    }

    /**
     * @return the refusal the room's host gives this machine, because the room runs another version or content of the mod, or {@code null} if this machine can join the room
     */
    public @Nullable JoinRefusal findJoinRefusal() {
        return this.joinRefusal;
    }

    /**
     * @return the estimated round trip time to the room's host, or {@link LatencyEstimate#UNKNOWN} if the network cannot estimate it
     */
    public @NotNull LatencyEstimate getLatencyEstimate() {
        return this.latency;
    }

    /**
     * @return {@code true} if this machine can join the room: it runs this machine's session identity, has a free place and its game has not started, {@code false} otherwise
     */
    public boolean isJoinable() {
        return this.joinRefusal == null && this.description.isOpen();
    }


    /**
     * @return the host, the number and the description, for logs
     */
    @Override
    public @NotNull String toString() {
        return this.host + "/" + this.number + " " + this.description + " " + this.latency +
               (this.joinRefusal == null ? "" : " (" + this.joinRefusal + ")");
    }
}

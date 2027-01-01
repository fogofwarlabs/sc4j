package org.fogofwarlabs.sc4j.net.discovery;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the join of a room on a network that does not check joins itself: the host's address and the password.
 *
 * @param <A> the type of the network's addresses
 */
final class DirectRoomJoin<A> implements RoomJoin<A> {
    private final @NotNull A host;
    private final @NotNull String password;

    DirectRoomJoin(@NotNull A host, @NotNull String password) {
        this.host     = host;
        this.password = password;
    }

    /**
     * @return the host's address on the network
     */
    @Override
    public @NotNull A getHost() {
        return this.host;
    }

    /**
     * @return the password of a private room, empty for a public room
     */
    @Override
    public @NotNull String getPassword() {
        return this.password;
    }

    /**
     * @return {@code null}: the network does not check joins itself
     */
    @Override
    public @Nullable JoinRefusal findRefusal() {
        return null;
    }
}

package org.fogofwarlabs.sc4j.net.discovery;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds this machine's join of a room before its lobby answers: the host's address, where the guest's lobby greets the host, the password the
 * guest gives, and the refusal of a network that checks a join itself before the lobby runs (an overlay whose host checks the identity and the
 * password when the channel opens). A network without such a check never refuses ({@link #direct}).
 *
 * @param <A> the type of the network's addresses
 */
public interface RoomJoin<A> {
    /**
     * Creates a {@link RoomJoin} instance of a room at a host's address on a network that does not check joins itself, for example an address a
     * person typed.
     *
     * @param <A>      the type of the network's addresses
     * @param host     the host's address
     * @param password the password of a private room, empty for a public room
     * @return the created {@link RoomJoin} instance
     */
    static <A> @NotNull RoomJoin<A> direct(@NotNull A host, @NotNull String password) {
        return new DirectRoomJoin<>(host, password);
    }


    /**
     * @return the host's address on the network
     */
    @NotNull A getHost();

    /**
     * @return the password of a private room, empty for a public room
     */
    @NotNull String getPassword();

    /**
     * @return why the host refused the join on the network, apart from its lobby's answer, or {@code null} if it did not
     */
    @Nullable JoinRefusal findRefusal();
}

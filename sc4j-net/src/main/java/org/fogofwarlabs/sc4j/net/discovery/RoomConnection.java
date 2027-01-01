package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;

/**
 * Holds the connection of one room, hosted or joined ({@link RoomNetwork#openHost()}, {@link RoomNetwork#openGuest}): the network the room
 * plays on and the directory that publishes or joins it. Its owner is the room, which may go on after the {@link RoomNetwork} closed.
 *
 * @param <A> the type of the network's addresses
 */
public final class RoomConnection<A> implements Closeable {
    private final @NotNull GameNetwork<A> network;
    private final @NotNull RoomDirectory<A> directory;

    /**
     * Creates a {@link RoomConnection} instance.
     *
     * @param network   the network, which the connection closes
     * @param directory the directory over the network, which the connection closes first
     */
    public RoomConnection(@NotNull GameNetwork<A> network, @NotNull RoomDirectory<A> directory) {
        this.network   = network;
        this.directory = directory;
    }

    /**
     * @return the network of the room
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.network;
    }

    /**
     * @return the directory that publishes the hosted room or joins the found one
     */
    public @NotNull RoomDirectory<A> getDirectory() {
        return this.directory;
    }


    /**
     * Closes the directory, then the network. Calling it again does nothing.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.directory::close,
                this.network::close
        );
    }
}

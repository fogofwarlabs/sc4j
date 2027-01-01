package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.net.lobby.GameStartSource;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Returns a given start from its first poll on, without a lobby.
 */
final class FixedStartSource implements GameStartSource<NetworkAddress> {
    private final @NotNull GameNetwork<NetworkAddress> network;
    private final @NotNull NetworkGameStart<NetworkAddress> start;

    private boolean polled;
    private boolean closed;

    /**
     * Creates a {@link FixedStartSource} instance that was not polled.
     *
     * @param network the network of the machine
     * @param start   the start of the machine
     */
    FixedStartSource(@NotNull GameNetwork<NetworkAddress> network, @NotNull NetworkGameStart<NetworkAddress> start) {
        this.network = network;
        this.start   = start;

        this.polled = false;
        this.closed = false;
    }

    /**
     * @return the network of the game
     */
    @Override
    public @NotNull GameNetwork<NetworkAddress> getNetwork() {
        return this.network;
    }

    /**
     * @return the given start, or {@code null} before the first poll
     */
    @Override
    public @Nullable NetworkGameStart<NetworkAddress> findStart() {
        return this.polled ? this.start : null;
    }

    /**
     * @return {@code true} if the source was closed, {@code false} otherwise
     */
    boolean isClosed() {
        return this.closed;
    }


    /**
     * Handles the pending messages of the source. After the first call {@link #findStart()} returns the start.
     */
    @Override
    public void poll() {
        this.polled = true;
    }

    /**
     * Closes the source. The network stays open.
     */
    @Override
    public void close() {
        this.closed = true;
    }
}

package org.fogofwarlabs.sc4j.net;

import org.jetbrains.annotations.NotNull;

/**
 * Reports every peer of a network of plain sockets as reachable directly; the connection calls do nothing ({@link PeerReachability#direct()}).
 */
final class DirectReachability implements PeerReachability<Object> {
    /**
     * The shared instance.
     */
    static final @NotNull DirectReachability INSTANCE = new DirectReachability();

    private DirectReachability() {
    }

    /**
     * @param peer the peer's address
     * @return {@link Reachability#REACHABLE}
     */
    @Override
    public @NotNull Reachability getReachability(@NotNull Object peer) {
        return Reachability.REACHABLE;
    }

    /**
     * @param peer the peer's address
     * @return {@code false}
     */
    @Override
    public boolean isRelayed(@NotNull Object peer) {
        return false;
    }


    /**
     * Connects a peer: nothing to open.
     *
     * @param peer the peer's address
     */
    @Override
    public void connect(@NotNull Object peer) {
    }

    /**
     * Keeps a peer: nothing to keep open.
     *
     * @param peer the peer's address
     */
    @Override
    public void keep(@NotNull Object peer) {
    }

    /**
     * Releases a kept peer: nothing to release.
     *
     * @param peer the peer's address
     */
    @Override
    public void release(@NotNull Object peer) {
    }

    /**
     * Disconnects a peer: nothing to close.
     *
     * @param peer the peer's address
     */
    @Override
    public void disconnect(@NotNull Object peer) {
    }
}

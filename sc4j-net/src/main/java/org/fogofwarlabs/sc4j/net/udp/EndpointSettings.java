package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;

/**
 * Holds what a {@link UdpDatagramEndpoint} is opened with: the local address, the longest datagram, whether other programs share the port,
 * how far multicast datagrams go and whether this machine receives them.
 */
public final class EndpointSettings {
    /**
     * The hops of a multicast datagram by default: it stays on the local network.
     */
    public static final int DEFAULT_MULTICAST_HOPS = 1;
    /**
     * The most hops of a multicast datagram.
     */
    public static final int MAXIMUM_MULTICAST_HOPS = 255;

    /**
     * Builds {@link EndpointSettings} instances.
     */
    public static final class Builder {
        private final @NotNull NetworkAddress address;

        private int maximumDatagramLength;
        private boolean portShared;

        private int multicastHops;
        private boolean multicastLoopback;

        /**
         * Creates a {@link Builder} instance with the defaults: datagrams of at most
         * {@value UdpDatagramEndpoint#DEFAULT_MAXIMUM_DATAGRAM_LENGTH} bytes, a port that is not shared, and multicast datagrams that stay on
         * the local network and reach this machine too.
         *
         * @param address the local IPv4 address, with the port {@value NetworkAddress#ANY_PORT} for any free one
         */
        public Builder(@NotNull NetworkAddress address) {
            this.address = address;

            this.maximumDatagramLength = UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH;
            this.portShared            = false;

            this.multicastHops     = DEFAULT_MULTICAST_HOPS;
            this.multicastLoopback = true;
        }

        /**
         * Sets the longest datagram the endpoint carries.
         *
         * @param length the length in bytes, {@code 1} to {@value UdpDatagramEndpoint#LARGEST_DATAGRAM_LENGTH}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the length is out of range
         */
        public @NotNull Builder setMaximumDatagramLength(int length) {
            if (length < 1 || length > UdpDatagramEndpoint.LARGEST_DATAGRAM_LENGTH) {
                throw Exceptions.newIllegalArgumentException("Invalid UDP datagram length: {0}", length);
            }

            this.maximumDatagramLength = length;

            return this;
        }

        /**
         * Sets whether other programs may bind the port too, for example the known port of a multicast service.
         *
         * @param shared {@code true} to share the port, {@code false} to keep it
         * @return this instance for chaining
         */
        public @NotNull Builder setPortShared(boolean shared) {
            this.portShared = shared;

            return this;
        }

        /**
         * Sets the hops of a multicast datagram: {@code 1} stays on the local network, each more passes one more router.
         *
         * @param hops the hops, {@code 0} to {@value #MAXIMUM_MULTICAST_HOPS}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the hops are out of range
         */
        public @NotNull Builder setMulticastHops(int hops) {
            if (hops < 0 || hops > MAXIMUM_MULTICAST_HOPS) {
                throw Exceptions.newIllegalArgumentException("Invalid multicast hops: {0}", hops);
            }

            this.multicastHops = hops;

            return this;
        }

        /**
         * Sets whether the programs of this machine receive the multicast datagrams the endpoint sends.
         *
         * @param loopback {@code true} if they do, {@code false} otherwise
         * @return this instance for chaining
         */
        public @NotNull Builder setMulticastLoopback(boolean loopback) {
            this.multicastLoopback = loopback;

            return this;
        }

        /**
         * Builds an {@link EndpointSettings} instance of the set values.
         *
         * @return the created {@link EndpointSettings} instance
         */
        public @NotNull EndpointSettings build() {
            return new EndpointSettings(this);
        }
    }


    private final @NotNull NetworkAddress address;

    private final int maximumDatagramLength;
    private final boolean portShared;

    private final int multicastHops;
    private final boolean multicastLoopback;

    private EndpointSettings(@NotNull Builder builder) {
        this.address = builder.address;

        this.maximumDatagramLength = builder.maximumDatagramLength;
        this.portShared            = builder.portShared;

        this.multicastHops     = builder.multicastHops;
        this.multicastLoopback = builder.multicastLoopback;
    }

    /**
     * @return the local address the endpoint binds
     */
    public @NotNull NetworkAddress getAddress() {
        return this.address;
    }

    /**
     * @return the longest datagram the endpoint carries, in bytes
     */
    public int getMaximumDatagramLength() {
        return this.maximumDatagramLength;
    }

    /**
     * @return {@code true} if other programs may bind the port too, {@code false} otherwise
     */
    public boolean isPortShared() {
        return this.portShared;
    }

    /**
     * @return the hops of a multicast datagram
     */
    public int getMulticastHops() {
        return this.multicastHops;
    }

    /**
     * @return {@code true} if the programs of this machine receive the multicast datagrams the endpoint sends, {@code false} otherwise
     */
    public boolean isMulticastLoopback() {
        return this.multicastLoopback;
    }
}

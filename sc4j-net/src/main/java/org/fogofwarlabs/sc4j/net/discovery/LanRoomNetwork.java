package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Finds, hosts and joins rooms on the local network: a {@link RoomList} over a {@link LanRoomDirectory} on a socket of its own, and a new
 * {@link LanNetwork} for each room. A hosted room binds the host address. The room list and a joined room bind any free port of the same interface,
 * except that a joined room whose host has a loopback address binds that address. The list asks the port of the host address: at that address
 * alone if it is a loopback address, otherwise at the loopback address and every broadcast address.
 */
public final class LanRoomNetwork implements RoomNetwork<NetworkAddress> {
    private static final @NotNull Logger LOGGER = Logger.of(LanRoomNetwork.class);

    private final @NotNull SessionIdentity identity;
    private final @NotNull NetworkAddress hostAddress;

    private @Nullable RoomConnection<NetworkAddress> connection;
    private @Nullable RoomList<NetworkAddress> list;

    private @Nullable String failure;
    private boolean closed;

    /**
     * Creates a {@link LanRoomNetwork} instance on every interface at {@link LanNetwork#DEFAULT_PORT} and opens its room list.
     *
     * @param identity this machine's session identity, which every member of a room must share
     */
    public LanRoomNetwork(@NotNull SessionIdentity identity) {
        this(identity, NetworkAddress.ofEveryInterface(LanNetwork.DEFAULT_PORT));
    }

    /**
     * Creates a {@link LanRoomNetwork} instance and opens its room list. A list that cannot be opened fails the network ({@link #getState()}).
     *
     * @param identity    this machine's session identity, which every member of a room must share
     * @param hostAddress the IPv4 address a hosted room binds, whose port the room list asks
     * @throws IllegalArgumentException if the host address is no IPv4 address
     */
    @OpenToMods("Sends only marked packets of the LAN rooms.")
    public LanRoomNetwork(@NotNull SessionIdentity identity, @NotNull NetworkAddress hostAddress) {
        this.identity    = identity;
        this.hostAddress = hostAddress;

        this.connection = null;
        this.list       = null;

        this.failure = null;
        this.closed  = false;

        this.open();
    }

    /**
     * @return {@link RoomNetworkState#READY} while the room list is open, {@link RoomNetworkState#FAILED} after it failed,
     *         {@link RoomNetworkState#CLOSED} once closed
     */
    @Override
    public @NotNull RoomNetworkState getState() {
        if (this.closed) {
            return RoomNetworkState.CLOSED;
        }

        return this.failure == null ? RoomNetworkState.READY : RoomNetworkState.FAILED;
    }

    /**
     * Describes why the network does not reach anybody.
     *
     * @param locale the language of the text, not used: the system words the reason
     * @return the reason to show, or {@code null} if nothing failed
     */
    @Override
    public @Nullable String describeFailure(@NotNull Locale locale) {
        return this.failure;
    }

    /**
     * @return the rooms of the last complete search, the ones this machine can join first, then those of another version of the mod
     */
    @Override
    public @NotNull List<@NotNull FoundRoom<NetworkAddress>> getRooms() {
        RoomList<NetworkAddress> current = this.list;

        return current == null ? List.of() : current.getRooms();
    }

    /**
     * @return {@code true} if the last complete search could ask nobody, {@code false} otherwise
     */
    @Override
    public boolean isSearchFailed() {
        RoomList<NetworkAddress> current = this.list;

        return current != null && current.isFailed();
    }


    /**
     * Carries out the searches of the room list. A list whose socket fails is closed.
     *
     * @return {@code true} if a search was completed, {@code false} otherwise
     */
    @Override
    public boolean update() {
        RoomConnection<NetworkAddress> opened = this.connection;
        RoomList<NetworkAddress> current = this.list;

        if (opened == null || current == null) {
            return false;
        }

        try {
            opened.getDirectory().poll();
        } catch (IOException exception) {
            this.closeList();
            this.fail(exception);

            return false;
        }

        return current.update();
    }

    /**
     * Searches again at once, or opens the room list again if it failed. Does nothing once closed.
     */
    @OpenToMods("Sends only marked packets of the LAN rooms.")
    @Override
    public void refresh() {
        RoomList<NetworkAddress> current = this.list;

        if (current != null) {
            current.refresh();
        } else if (!this.closed) {
            this.open();
        }
    }

    /**
     * Opens the connection of a room this machine hosts at the host address.
     *
     * @return the connection, which the caller closes
     * @throws IOException           if the host address cannot be bound, for example because another program uses its port
     * @throws IllegalStateException if the network is closed
     */
    @OpenToMods("Sends only marked packets of the LAN rooms.")
    @Override
    public @NotNull RoomConnection<NetworkAddress> openHost() throws IOException {
        return this.connect(this.hostAddress);
    }

    /**
     * Opens the connection to a room of another machine at any free port.
     *
     * @param host the address of the room's host
     * @return the connection, which the caller closes
     * @throws IOException           if no port can be bound
     * @throws IllegalStateException if the network is closed
     */
    @OpenToMods("Sends only marked packets of the LAN rooms.")
    @Override
    public @NotNull RoomConnection<NetworkAddress> openGuest(@NotNull NetworkAddress host) throws IOException {
        return this.connect((host.isLoopback() ? host : this.hostAddress).withPort(NetworkAddress.ANY_PORT));
    }

    private @NotNull RoomConnection<NetworkAddress> connect(@NotNull NetworkAddress address) throws IOException {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The room network is closed.");
        }

        List<NetworkAddress> queryTargets = this.hostAddress.isLoopback()
                                            ? List.of(this.hostAddress)
                                            : LanRoomDirectory.findBroadcastTargets(this.hostAddress.getPort());
        LanNetwork network = LanNetwork.open(address);

        return new RoomConnection<>(network, new LanRoomDirectory(network, NetworkClock.SYSTEM, this.identity, queryTargets));
    }

    private void open() {
        try {
            RoomConnection<NetworkAddress> opened = this.connect(this.hostAddress.withPort(NetworkAddress.ANY_PORT));

            this.connection = opened;
            this.list       = new RoomList<>(opened.getDirectory());

            this.failure = null;
        } catch (IOException exception) {
            this.fail(exception);
        }
    }

    private void fail(@NotNull IOException exception) {
        LOGGER.warning("ROOMS: the room list of the local network failed: {0}", exception.getMessage());

        this.failure = Objects.requireNonNullElse(exception.getMessage(), exception.toString());
    }

    private void closeList() {
        RoomConnection<NetworkAddress> opened = this.connection;

        this.connection = null;
        this.list       = null;

        if (opened != null) {
            opened.close();
        }
    }


    /**
     * Closes the room list and its socket; an open room has its own. Calling it again does nothing.
     */
    @Override
    public void close() {
        this.closed = true;

        this.closeList();
    }
}

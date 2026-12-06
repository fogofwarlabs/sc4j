package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.transfer.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Exchanges the map of a room between its host and the members that miss it, over the engine's {@link TransferService} on the network's
 * transfer port: the host offers the room's map ({@link #offer}), and a member that does not have it downloads it from the host
 * ({@link #request}), with the transfer's flow control, resume and digest check; a received map whose contents have the reference's digest is
 * kept ({@link LobbyMaps#addMap}). A map is offered under a key made of its name and digest, so a member finds it without asking.
 * <p>
 * The exchange is not thread-safe; its owner polls it ({@link #poll()}) and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public final class MapExchange<A> implements Closeable {
    /**
     * The longest map a member receives, in bytes.
     */
    public static final int MAXIMUM_MAP_LENGTH = 1 << 28;

    private static final @NotNull Logger LOGGER = Logger.of(MapExchange.class);

    /**
     * Creates a {@link MapExchange} instance on the transfer port of a network ({@link TransferService#open}).
     *
     * @param <A>     the type of the network's addresses
     * @param network the network, whose transfer port the exchange opens and closes
     * @param clock   the clock of the transfers
     * @param maps    the maps of this machine
     * @return the created {@link MapExchange} instance
     * @throws IllegalStateException if the transfer port is open already
     */
    public static <A> @NotNull MapExchange<A> open(@NotNull GameNetwork<A> network, @NotNull NetworkClock clock, @NotNull LobbyMaps maps) {
        return new MapExchange<>(TransferService.open(network, clock), maps);
    }

    /**
     * Creates the transfer key of a map: the SHA-256 of its name's UTF-8 bytes and its digest.
     *
     * @param map the map
     * @return the created key
     */
    public static @NotNull TransferKey createKey(@NotNull MapReference map) {
        byte[] name = map.getName().getBytes(StandardCharsets.UTF_8);
        byte[] digest = map.getDigest();
        byte[] named = new byte[name.length + digest.length];

        System.arraycopy(name, 0, named, 0, name.length);
        System.arraycopy(digest, 0, named, name.length, digest.length);

        return TransferKey.of(DigestUtils.sha256(named));
    }


    private final @NotNull TransferService<A> transfers;
    private final @NotNull LobbyMaps maps;

    private @Nullable TransferOffer offer;

    private @Nullable MapReference requested;
    private @NotNull LobbyMapState state;

    private @Nullable TransferDownload<A> download;
    private @Nullable ByteArrayTransferSink sink;

    /**
     * Creates a {@link MapExchange} instance over a transfer service.
     *
     * @param transfers the transfer service, which the exchange owns and closes
     * @param maps      the maps of this machine
     */
    public MapExchange(@NotNull TransferService<A> transfers, @NotNull LobbyMaps maps) {
        this.transfers = transfers;
        this.maps      = maps;

        this.offer = null;

        this.requested = null;
        this.state     = LobbyMapState.UNKNOWN;

        this.download = null;
        this.sink     = null;
    }

    /**
     * @return the map this member asked for last, or {@code null} before the first request
     */
    public @Nullable MapReference getRequestedMap() {
        return this.requested;
    }

    /**
     * @return whether this member has the map it asked for last
     */
    public @NotNull LobbyMapState getState() {
        return this.state;
    }

    /**
     * Returns how much of the map asked for last this member has: all of it once it is present, the received part of a running download (less
     * than all of it), nothing otherwise.
     *
     * @return the progress, {@code 0} to {@value RoomMember#COMPLETE_MAP_PROGRESS} percent
     */
    public int getProgress() {
        if (this.state == LobbyMapState.PRESENT) {
            return RoomMember.COMPLETE_MAP_PROGRESS;
        }

        TransferDownload<A> running = this.download;
        TransferPayload payload = running == null ? null : running.getPayload();

        if (running == null || payload == null || payload.getSize() <= 0) {
            return 0;
        }

        long received = Math.min(running.getReceivedBytes(), payload.getSize());

        return (int) Math.min(RoomMember.COMPLETE_MAP_PROGRESS - 1, received * RoomMember.COMPLETE_MAP_PROGRESS / payload.getSize());
    }

    /**
     * @return the running download of the map, for its progress, or {@code null} if none runs
     */
    public @Nullable TransferDownload<A> getDownload() {
        return this.download;
    }

    /**
     * @return the transfer service of the exchange
     */
    public @NotNull TransferService<A> getTransfers() {
        return this.transfers;
    }


    /**
     * Offers a map at the host instead of the map offered before; a map this machine cannot send ({@link LobbyMaps#readMap} gives none) is not
     * offered, and a member's download of it fails.
     *
     * @param map the map
     * @throws IOException if the map cannot be read
     */
    public void offer(@NotNull MapReference map) throws IOException {
        TransferOffer previous = this.offer;
        byte[] contents = this.maps.readMap(map);

        if (previous != null) {
            previous.withdraw();
        }

        this.offer = contents == null ? null : this.transfers.offer(createKey(map), new ByteArrayTransferSource(contents));
    }

    /**
     * Makes sure this member has a map: a map it has is present at once, otherwise it downloads the map from the host. A request of the map
     * asked for last does nothing; another map cancels the running download.
     *
     * @param host the host's address
     * @param map  the map
     * @return whether this member has the map now
     */
    public @NotNull LobbyMapState request(@NotNull A host, @NotNull MapReference map) {
        MapReference previous = this.requested;

        if (previous != null && previous.isSameMap(map)) {
            return this.state;
        }

        this.cancelDownload();
        this.requested = map;

        if (this.maps.hasMap(map)) {
            this.state = LobbyMapState.PRESENT;
        } else {
            ByteArrayTransferSink created = new ByteArrayTransferSink(MAXIMUM_MAP_LENGTH);

            this.sink     = created;
            this.download = this.transfers.request(host, createKey(map), created);
            this.state    = LobbyMapState.TRANSFERRING;
        }

        return this.state;
    }

    /**
     * Carries out the transfers and keeps a completed map: a map whose contents have the reference's digest and that the maps take is present,
     * any other end of the download leaves it missing.
     *
     * @throws IOException if the transfer port fails
     */
    public void poll() throws IOException {
        this.transfers.update();

        TransferDownload<A> running = this.download;
        ByteArrayTransferSink received = this.sink;
        MapReference map = this.requested;

        if (running == null || received == null || map == null || !running.isDone()) {
            return;
        }

        this.download = null;
        this.sink     = null;
        this.state    = LobbyMapState.MISSING;

        byte[] contents = received.toByteArray();

        if (running.getState() == TransferState.COMPLETE && MapReference.create(map.getName(), contents).isSameMap(map)) {
            // A map that cannot be stored stays missing: the member says so and the host cannot start.
            try {
                this.maps.addMap(map, contents);
                this.state = LobbyMapState.PRESENT;
            } catch (IOException exception) {
                LOGGER.exception(LogLevel.WARNING, exception, "LOBBY: the map {0} cannot be stored.", map.getName());
            }
        }
    }

    private void cancelDownload() {
        TransferDownload<A> running = this.download;

        if (running != null) {
            running.cancel();
        }

        this.download = null;
        this.sink     = null;
    }

    /**
     * Ends every transfer and closes the transfer port. A port that cannot be closed is logged and ignored.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.transfers::close
        );
    }
}

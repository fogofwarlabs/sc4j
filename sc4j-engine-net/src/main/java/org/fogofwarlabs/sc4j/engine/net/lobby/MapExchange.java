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
import java.security.MessageDigest;

/**
 * Exchanges the map of a room between its host and the members that miss it, over a {@link TransferService} on the network's transfer port.
 * <p>
 * The host offers the room's map from the source its maps open ({@link #offer}, {@link LobbyMaps#openMap}) under a key made of the map's name
 * and digest ({@link #createKey}). A member that misses the map downloads it from the host into the receiver its maps create
 * ({@link #request}, {@link LobbyMaps#createReceiver}), resuming after the bytes the receiver holds. A received map whose contents have the
 * reference's size and digest is kept ({@link MapReceiver#keep()}). The receiver of a failed or cancelled download is closed without keeping;
 * it is emptied first ({@link MapReceiver#truncate()}) when the contents fail the size or the digest, the map is larger than the receiver
 * takes or the receiver could not be read or written.
 * <p>
 * The exchange is not thread-safe; its owner polls it ({@link #poll()}) and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public final class MapExchange<A> implements Closeable {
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

    /**
     * Checks whether a failure of a download leaves bytes that no later download can resume after.
     */
    private static boolean isBadBytesFailure(@Nullable TransferFailure failure) {
        return failure == TransferFailure.VERIFICATION_FAILED || failure == TransferFailure.TOO_LARGE || failure == TransferFailure.STORAGE_FAILED;
    }


    private final @NotNull TransferService<A> transfers;
    private final @NotNull LobbyMaps maps;

    private @Nullable TransferOffer offer;
    private @Nullable TransferSource offered;

    private @Nullable MapReference requested;
    private @NotNull LobbyMapState state;

    private @Nullable TransferDownload<A> download;
    private @Nullable MapReceiver receiver;

    /**
     * Creates a {@link MapExchange} instance over a transfer service.
     *
     * @param transfers the transfer service, which the exchange owns and closes
     * @param maps      the maps of this machine
     */
    public MapExchange(@NotNull TransferService<A> transfers, @NotNull LobbyMaps maps) {
        this.transfers = transfers;
        this.maps      = maps;

        this.offer   = null;
        this.offered = null;

        this.requested = null;
        this.state     = LobbyMapState.UNKNOWN;

        this.download = null;
        this.receiver = null;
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
     * Offers a map at the host in place of the map offered before, whose source is closed. A map this machine cannot send
     * ({@link LobbyMaps#openMap} gives none) is not offered, and a member's download of it fails.
     *
     * @param map the map
     * @throws IOException if the map cannot be opened
     */
    public void offer(@NotNull MapReference map) throws IOException {
        this.withdrawOffer();

        TransferSource source = this.maps.openMap(map);

        if (source == null) {
            return;
        }

        byte[] digest = map.getDigest();

        try {
            TransferPayload payload = digest.length == TransferPayload.DIGEST_LENGTH
                                      ? TransferPayload.of(source.getSize(), digest)
                                      : TransferPayload.of(source);

            this.offer   = this.transfers.offer(createKey(map), payload, source);
            this.offered = source;
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    source::close
            );

            throw exception;
        }
    }

    /**
     * Requests a map for this member: a map it has is present at once, otherwise it downloads the map from the host into a receiver of its
     * maps; a map it cannot create a receiver for is missing. A request of the map asked for last does nothing; another map cancels the
     * running download.
     *
     * @param host the host's address
     * @param map  the map
     * @return whether this member has the map after the request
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

            return this.state;
        }

        try {
            MapReceiver created = this.maps.createReceiver(map);

            this.receiver = created;
            this.download = this.transfers.request(host, createKey(map), created);
            this.state    = LobbyMapState.TRANSFERRING;
        } catch (IOException exception) {
            LOGGER.exception(LogLevel.WARNING, exception, "LOBBY: the map {0} cannot be received.", map.getName());
            this.state = LobbyMapState.MISSING;
        }

        return this.state;
    }

    /**
     * Carries out the transfers and keeps a completed map. A map whose contents have the reference's size and digest and that the receiver
     * keeps is present; any other end of the download leaves it missing. A download whose announced contents do not have the reference's size
     * and digest is cancelled at once and its received bytes are dropped. The bytes of a download that failed with
     * {@link TransferFailure#VERIFICATION_FAILED}, {@link TransferFailure#TOO_LARGE} or {@link TransferFailure#STORAGE_FAILED} are dropped too;
     * any other failed download keeps them.
     *
     * @throws IOException if the transfer port fails
     */
    public void poll() throws IOException {
        this.transfers.update();

        TransferDownload<A> running = this.download;
        MapReceiver received = this.receiver;
        MapReference map = this.requested;

        if (running == null || received == null || map == null) {
            return;
        }

        TransferPayload payload = running.getPayload();
        boolean matching = payload != null && payload.getSize() == map.getSize() && MessageDigest.isEqual(payload.getDigest(), map.getDigest());

        if (!running.isDone() && payload != null && !matching) {
            running.cancel();
            IgnoreException.execute(
                    received::truncate
            );
        }

        if (!running.isDone()) {
            return;
        }

        this.download = null;
        this.receiver = null;
        this.state    = LobbyMapState.MISSING;

        if (running.getState() == TransferState.FAILED && isBadBytesFailure(running.getFailure())) {
            IgnoreException.execute(
                    received::truncate
            );
        }

        // A map that cannot be kept stays missing.
        try {
            if (running.getState() == TransferState.COMPLETE && matching) {
                received.keep();
                this.state = LobbyMapState.PRESENT;
            }
        } catch (IOException exception) {
            LOGGER.exception(LogLevel.WARNING, exception, "LOBBY: the map {0} cannot be stored.", map.getName());
        } finally {
            IgnoreException.execute(
                    received::close
            );
        }
    }

    private void withdrawOffer() {
        TransferOffer previous = this.offer;
        TransferSource source = this.offered;

        if (previous != null) {
            previous.withdraw();
        }

        if (source != null) {
            IgnoreException.execute(
                    source::close
            );
        }

        this.offer   = null;
        this.offered = null;
    }

    private void cancelDownload() {
        TransferDownload<A> running = this.download;
        MapReceiver created = this.receiver;

        if (running != null) {
            running.cancel();
        }

        if (created != null) {
            IgnoreException.execute(
                    created::close
            );
        }

        this.download = null;
        this.receiver = null;
    }

    /**
     * Ends every transfer, closes the transfer port and releases the offered source and the running download's receiver. A port, source or
     * receiver that cannot be closed is logged and ignored.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.transfers::close
        );

        this.withdrawOffer();
        this.cancelDownload();
    }
}

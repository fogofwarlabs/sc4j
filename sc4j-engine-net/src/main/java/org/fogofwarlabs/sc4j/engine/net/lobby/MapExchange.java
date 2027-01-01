package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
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
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Exchanges the files of a room between its host and the members that miss them, over a {@link TransferService} on the network's transfer
 * port: the room's map ({@link LobbyFileKind#MAP}, from the lobby's {@link LobbyMaps}) and the files of other kinds a game adds, each kind from
 * its own store ({@link #setStore}). The methods without a kind are those of the map.
 * <p>
 * The host offers a file of a kind from the source the kind's store opens ({@link #offer}, {@link LobbyMaps#openMap}) under a key made of the
 * kind's name, the file's name and its digest ({@link #createKey}); each kind has one offer at a time. A member that misses a file downloads it
 * from the host into the receiver the kind's store creates ({@link #request}, {@link LobbyMaps#createReceiver}), resuming after the bytes the
 * receiver holds; each kind has one request at a time. A request of the file that is missing after a download that a later one can heal
 * (timed out, refused, cancelled or closed) downloads it again, up to {@value #MAXIMUM_ATTEMPTS} downloads of the file in all.
 * A received file whose contents have the reference's size and digest is kept ({@link MapReceiver#keep()}). The receiver of a failed or
 * cancelled download is closed without keeping; it is emptied first ({@link MapReceiver#truncate()}) when the contents fail the size or the
 * digest, the file is larger than the receiver takes or the receiver could not be read or written.
 * <p>
 * The exchange is not thread-safe; its owner polls it ({@link #poll()}) and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public final class MapExchange<A> implements Closeable {
    private static final @NotNull Logger LOGGER = Logger.of(MapExchange.class);

    /**
     * Separates the kind's name from the file's name in a transfer key.
     */
    private static final byte KEY_SEPARATOR = 0;

    /**
     * The most downloads of one requested file, the first included.
     */
    private static final int MAXIMUM_ATTEMPTS = 3;

    /**
     * Holds the exchange of one kind of files: the kind's store, the host's offer and the member's request.
     */
    private final class KindExchange {
        private final @NotNull LobbyFileKind kind;
        private final @NotNull LobbyMaps store;

        private @Nullable TransferOffer offer;
        private @Nullable TransferSource offered;

        private @Nullable MapReference requested;
        private @NotNull LobbyMapState state;
        private int attempts;
        private boolean retryable;

        private @Nullable TransferDownload<A> download;
        private @Nullable MapReceiver receiver;

        private KindExchange(@NotNull LobbyFileKind kind, @NotNull LobbyMaps store) {
            this.kind  = kind;
            this.store = store;

            this.offer   = null;
            this.offered = null;

            this.requested = null;
            this.state     = LobbyMapState.UNKNOWN;
            this.attempts  = 0;
            this.retryable = false;

            this.download = null;
            this.receiver = null;
        }

        private boolean canRetry() {
            return this.state == LobbyMapState.MISSING && this.retryable && this.attempts < MAXIMUM_ATTEMPTS;
        }

        private int getProgress() {
            if (this.state == LobbyMapState.PRESENT) {
                return RoomMember.COMPLETE_MAP_PROGRESS;
            }

            TransferDownload<A> running = this.download;
            TransferPayload payload = running == null ? null : running.findPayload();

            if (running == null || payload == null || payload.getSize() <= 0) {
                return 0;
            }

            long received = Math.min(running.getReceivedBytes(), payload.getSize());

            return (int) Math.min(RoomMember.COMPLETE_MAP_PROGRESS - 1, received * RoomMember.COMPLETE_MAP_PROGRESS / payload.getSize());
        }


        private void offer(@NotNull MapReference file) throws IOException {
            this.withdrawOffer();

            TransferSource source = this.store.openMap(file);

            if (source == null) {
                return;
            }

            byte[] digest = file.getDigest();

            try {
                TransferPayload payload = digest.length == TransferPayload.DIGEST_LENGTH
                                          ? TransferPayload.of(source.getSize(), digest)
                                          : TransferPayload.of(source);

                this.offer   = MapExchange.this.transfers.offer(createKey(this.kind, file), payload, source);
                this.offered = source;
            } catch (IOException | RuntimeException exception) {
                IgnoreException.execute(
                        source::close
                );

                throw exception;
            }
        }

        private @NotNull LobbyMapState request(@NotNull A host, @NotNull MapReference file) {
            MapReference previous = this.requested;

            boolean same = previous != null && previous.isSameMap(file);

            if (same && !this.canRetry()) {
                return this.state;
            }

            this.cancelDownload();
            this.requested = file;
            this.attempts  = same ? this.attempts : 0;
            this.retryable = false;

            if (this.store.hasMap(file)) {
                this.state = LobbyMapState.PRESENT;

                return this.state;
            }

            try {
                MapReceiver created = this.store.createReceiver(file);

                this.receiver = created;
                this.download = MapExchange.this.transfers.request(host, createKey(this.kind, file), created);
                this.state    = LobbyMapState.TRANSFERRING;
                this.attempts++;
            } catch (IOException exception) {
                LOGGER.exception(LogLevel.WARNING, exception, "LOBBY: the {0} {1} cannot be received.", this.kind, file.getName());
                this.state = LobbyMapState.MISSING;
            }

            return this.state;
        }

        private void poll() {
            TransferDownload<A> running = this.download;
            MapReceiver received = this.receiver;
            MapReference file = this.requested;

            if (running == null || received == null || file == null) {
                return;
            }

            TransferPayload payload = running.findPayload();
            boolean matching = payload != null && payload.getSize() == file.getSize() && MessageDigest.isEqual(payload.getDigest(), file.getDigest());

            if (!running.isDone() && payload != null && !matching) {
                running.cancel();
                IgnoreException.execute(
                        received::truncate
                );
            }

            if (!running.isDone()) {
                return;
            }

            this.download  = null;
            this.receiver  = null;
            this.state     = LobbyMapState.MISSING;
            this.retryable = running.getState() == TransferState.FAILED && isPassingFailure(running.findFailure());

            if (running.getState() == TransferState.FAILED && isBadBytesFailure(running.findFailure())) {
                IgnoreException.execute(
                        received::truncate
                );
            }

            // A file that cannot be kept stays missing.
            try {
                if (running.getState() == TransferState.COMPLETE && matching) {
                    received.keep();
                    this.state = LobbyMapState.PRESENT;
                }
            } catch (IOException exception) {
                LOGGER.exception(LogLevel.WARNING, exception, "LOBBY: the {0} {1} cannot be stored.", this.kind, file.getName());
                this.retryable = false;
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
    }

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
     * Creates the transfer key of a map ({@link #createKey(LobbyFileKind, MapReference)} of {@link LobbyFileKind#MAP}).
     *
     * @param map the map
     * @return the created key
     */
    public static @NotNull TransferKey createKey(@NotNull MapReference map) {
        return createKey(LobbyFileKind.MAP, map);
    }

    /**
     * Creates the transfer key of a file of a kind: the SHA-256 of the kind's name, a zero byte, the file's name (both UTF-8) and its digest.
     *
     * @param kind the kind of the file
     * @param file the file
     * @return the created key
     */
    public static @NotNull TransferKey createKey(@NotNull LobbyFileKind kind, @NotNull MapReference file) {
        byte[] kindName = kind.getName().getBytes(StandardCharsets.UTF_8);
        byte[] name = file.getName().getBytes(StandardCharsets.UTF_8);
        byte[] digest = file.getDigest();
        ByteBuffer named = ByteBuffer.allocate(kindName.length + 1 + name.length + digest.length);

        named.put(kindName).put(KEY_SEPARATOR).put(name).put(digest);

        return TransferKey.of(DigestUtils.sha256(named.array()));
    }

    /**
     * Checks whether a failure of a download leaves bytes that no later download can resume after.
     */
    private static boolean isBadBytesFailure(@Nullable TransferFailure failure) {
        return failure == TransferFailure.VERIFICATION_FAILED || failure == TransferFailure.TOO_LARGE || failure == TransferFailure.STORAGE_FAILED;
    }

    /**
     * Checks whether a failure of a download is one that a later download can heal.
     */
    private static boolean isPassingFailure(@Nullable TransferFailure failure) {
        return failure == TransferFailure.REFUSED || failure == TransferFailure.TIMED_OUT || failure == TransferFailure.CANCELLED_BY_PEER
               || failure == TransferFailure.CLOSED;
    }


    private final @NotNull TransferService<A> transfers;
    private final @NotNull Map<@NotNull LobbyFileKind, @NotNull KindExchange> kinds;

    /**
     * Creates a {@link MapExchange} instance over a transfer service.
     *
     * @param transfers the transfer service, which the exchange owns and closes
     * @param maps      the maps of this machine, the store of {@link LobbyFileKind#MAP}
     */
    public MapExchange(@NotNull TransferService<A> transfers, @NotNull LobbyMaps maps) {
        this.transfers = transfers;
        this.kinds     = new LinkedHashMap<>();

        this.kinds.put(LobbyFileKind.MAP, new KindExchange(LobbyFileKind.MAP, maps));
    }

    /**
     * @return the map this member asked for last, or {@code null} before the first request
     */
    public @Nullable MapReference findRequestedMap() {
        return this.findRequestedMap(LobbyFileKind.MAP);
    }

    /**
     * Returns the file of a kind this member asked for last.
     *
     * @param kind the kind
     * @return the file, or {@code null} before the first request of the kind
     * @throws IllegalArgumentException if the exchange has no store of the kind
     */
    public @Nullable MapReference findRequestedMap(@NotNull LobbyFileKind kind) {
        return this.requireKind(kind).requested;
    }

    /**
     * @return whether this member has the map it asked for last
     */
    public @NotNull LobbyMapState getState() {
        return this.getState(LobbyFileKind.MAP);
    }

    /**
     * Returns whether this member has the file of a kind it asked for last.
     *
     * @param kind the kind
     * @return the state of the file, {@link LobbyMapState#UNKNOWN} before the first request of the kind
     * @throws IllegalArgumentException if the exchange has no store of the kind
     */
    public @NotNull LobbyMapState getState(@NotNull LobbyFileKind kind) {
        return this.requireKind(kind).state;
    }

    /**
     * Returns how much of the map asked for last this member has: all of it once it is present, the received part of a running download (less
     * than all of it), nothing otherwise.
     *
     * @return the progress, {@code 0} to {@value RoomMember#COMPLETE_MAP_PROGRESS} percent
     */
    public int getProgress() {
        return this.getProgress(LobbyFileKind.MAP);
    }

    /**
     * Returns how much of the file of a kind asked for last this member has: all of it once it is present, the received part of a running
     * download (less than all of it), nothing otherwise.
     *
     * @param kind the kind
     * @return the progress, {@code 0} to {@value RoomMember#COMPLETE_MAP_PROGRESS} percent
     * @throws IllegalArgumentException if the exchange has no store of the kind
     */
    public int getProgress(@NotNull LobbyFileKind kind) {
        return this.requireKind(kind).getProgress();
    }

    /**
     * @return the running download of the map, for its progress, or {@code null} if none runs
     */
    public @Nullable TransferDownload<A> findDownload() {
        return this.findDownload(LobbyFileKind.MAP);
    }

    /**
     * Returns the running download of the file of a kind, for its progress.
     *
     * @param kind the kind
     * @return the download, or {@code null} if none runs
     * @throws IllegalArgumentException if the exchange has no store of the kind
     */
    public @Nullable TransferDownload<A> findDownload(@NotNull LobbyFileKind kind) {
        return this.requireKind(kind).download;
    }

    /**
     * @return the transfer service of the exchange
     */
    public @NotNull TransferService<A> getTransfers() {
        return this.transfers;
    }

    /**
     * Sets the store of the files of a kind on this machine: whether it has a file, the contents the host sends and the receiver a member
     * receives a missing file into. A store set before for the kind is replaced; its offer is withdrawn and its download cancelled.
     *
     * @param kind  the kind
     * @param store the files of the kind on this machine
     */
    public void setStore(@NotNull LobbyFileKind kind, @NotNull LobbyMaps store) {
        KindExchange previous = this.kinds.put(kind, new KindExchange(kind, store));

        if (previous != null) {
            previous.withdrawOffer();
            previous.cancelDownload();
        }
    }


    /**
     * Offers a map at the host in place of the map offered before, whose source is closed. A map this machine cannot send
     * ({@link LobbyMaps#openMap} gives none) is not offered, and a member's download of it fails.
     *
     * @param map the map
     * @throws IOException if the map cannot be opened
     */
    public void offer(@NotNull MapReference map) throws IOException {
        this.offer(LobbyFileKind.MAP, map);
    }

    /**
     * Offers a file of a kind at the host in place of the file of the kind offered before, whose source is closed. A file the kind's store
     * cannot send ({@link LobbyMaps#openMap} gives none) is not offered, and a member's download of it fails.
     *
     * @param kind the kind
     * @param file the file
     * @throws IOException              if the file cannot be opened
     * @throws IllegalArgumentException if the exchange has no store of the kind
     */
    public void offer(@NotNull LobbyFileKind kind, @NotNull MapReference file) throws IOException {
        this.requireKind(kind).offer(file);
    }

    /**
     * Requests a map for this member ({@link #request(Object, LobbyFileKind, MapReference)} of {@link LobbyFileKind#MAP}).
     *
     * @param host the host's address
     * @param map  the map
     * @return whether this member has the map after the request
     */
    public @NotNull LobbyMapState request(@NotNull A host, @NotNull MapReference map) {
        return this.request(host, LobbyFileKind.MAP, map);
    }

    /**
     * Requests a file of a kind for this member: a file the kind's store has is present at once, otherwise it downloads the file from the host
     * into a receiver of the store; a file it cannot create a receiver for is missing. A request of the file of the kind asked for last does
     * nothing while it is present or transferring; while it is missing after a download that timed out, was refused, cancelled by the host or
     * closed, it downloads the file again, up to {@value #MAXIMUM_ATTEMPTS} downloads in all. Another file cancels the kind's running download.
     *
     * @param host the host's address
     * @param kind the kind
     * @param file the file
     * @return whether this member has the file after the request
     * @throws IllegalArgumentException if the exchange has no store of the kind
     */
    public @NotNull LobbyMapState request(@NotNull A host, @NotNull LobbyFileKind kind, @NotNull MapReference file) {
        return this.requireKind(kind).request(host, file);
    }

    /**
     * Carries out the transfers and keeps the completed files. A file whose contents have the reference's size and digest and that the receiver
     * keeps is present; any other end of the download leaves it missing. A download whose announced contents do not have the reference's size
     * and digest is cancelled at once and its received bytes are dropped. The bytes of a download that failed with
     * {@link TransferFailure#VERIFICATION_FAILED}, {@link TransferFailure#TOO_LARGE} or {@link TransferFailure#STORAGE_FAILED} are dropped too;
     * any other failed download keeps them.
     *
     * @throws IOException if the transfer port fails
     */
    public void poll() throws IOException {
        this.transfers.poll();

        for (KindExchange exchange : this.kinds.values()) {
            exchange.poll();
        }
    }

    private @NotNull KindExchange requireKind(@NotNull LobbyFileKind kind) {
        KindExchange exchange = this.kinds.get(kind);

        if (exchange == null) {
            throw Exceptions.newIllegalArgumentException("The exchange has no store of the kind {0}.", kind);
        }

        return exchange;
    }

    /**
     * Ends every transfer, closes the transfer port and releases the offered sources and the running downloads' receivers. A port, source or
     * receiver that cannot be closed is logged and ignored.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.transfers::close
        );

        for (KindExchange exchange : this.kinds.values()) {
            exchange.withdrawOffer();
            exchange.cancelDownload();
        }
    }
}

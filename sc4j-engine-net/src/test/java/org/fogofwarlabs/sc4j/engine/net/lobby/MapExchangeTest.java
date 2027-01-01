package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.transfer.TransferDownload;
import org.fogofwarlabs.sc4j.net.transfer.TransferFailure;
import org.fogofwarlabs.sc4j.net.transfer.TransferPayload;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Tests the exchange of a room's map over the transfer port: streaming, resuming, size limits, digest checks, downloading again after a refusal
 * and files of another kind, with generated contents and with map folders.
 */
final class MapExchangeTest {
    private static final long VAST_MAP_LENGTH = (1L << 28) + (1L << 20);
    private static final long SMALL_MAP_LENGTH = 1L << 22;
    private static final long HELD_BYTES = SMALL_MAP_LENGTH / 2;

    private static final int PATTERN_LENGTH = 1 << 16;
    private static final long PATTERN_SEED = 1L;
    private static final long OTHER_PATTERN_SEED = 2L;

    private static final @NotNull String DOWNLOAD_FOLDER = "downloads";
    private static final @NotNull String MAP_EXTENSION = ".map";

    private static final long ROUND_MILLIS = 16L;
    private static final int ROUND_LIMIT = 100_000;

    /**
     * Holds contents generated from a pattern: the byte at an offset is the pattern's byte at the offset within its block plus the block number.
     */
    private static final class GeneratedContents implements TransferSource {
        private final byte @NotNull [] pattern;
        private final long size;

        private GeneratedContents(long seed, long size) {
            this.pattern = new byte[PATTERN_LENGTH];
            this.size    = size;

            new SplittableRandom(seed).nextBytes(this.pattern);
        }

        @Override
        public long getSize() {
            return this.size;
        }


        @Override
        public void read(long offset, @NotNull ByteBuffer target) throws IOException {
            if (offset < 0L || offset + target.remaining() > this.size) {
                throw Exceptions.newIOException("The contents of {0} bytes have no {1} bytes at {2}.", this.size, target.remaining(), offset);
            }

            for (long position = offset; target.hasRemaining(); ) {
                int inBlock = (int) (position % PATTERN_LENGTH);
                int index = (int) ((inBlock + position / PATTERN_LENGTH) % PATTERN_LENGTH);
                int run = Math.min(target.remaining(), Math.min(PATTERN_LENGTH - index, PATTERN_LENGTH - inBlock));

                target.put(this.pattern, index, run);
                position += run;
            }
        }
    }

    /**
     * Receives generated contents without holding them: counts the bytes, checks each written byte against the contents and generates the
     * bytes it holds when they are read.
     */
    private static final class CheckingReceiver implements MapReceiver {
        private final @NotNull GeneratedContents expected;
        private final long maximumLength;

        private long length;
        private long writtenBytes;
        private boolean kept;
        private boolean closed;

        private CheckingReceiver(@NotNull GeneratedContents expected, long maximumLength, long heldBytes) {
            this.expected      = expected;
            this.maximumLength = maximumLength;

            this.length       = heldBytes;
            this.writtenBytes = 0L;
            this.kept         = false;
            this.closed       = false;
        }

        @Override
        public long getLength() {
            return this.length;
        }

        @Override
        public long getMaximumLength() {
            return this.maximumLength;
        }


        @Override
        public void read(long offset, @NotNull ByteBuffer target) throws IOException {
            if (offset + target.remaining() > this.length) {
                throw Exceptions.newIOException("The receiver holds {0} bytes.", this.length);
            }

            this.expected.read(offset, target);
        }

        @Override
        public void write(@NotNull ByteBuffer data) throws IOException {
            ByteBuffer wanted = ByteBuffer.allocate(data.remaining());

            this.expected.read(this.length, wanted);

            if (!wanted.flip().equals(data)) {
                throw Exceptions.newIOException("The received bytes at {0} differ from the contents.", this.length);
            }

            this.length += data.remaining();
            this.writtenBytes += data.remaining();
            data.position(data.limit());
        }

        @Override
        public void truncate() {
            this.length = 0L;
        }

        @Override
        public void keep() {
            this.kept = true;
        }

        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Holds one generated map of a machine, or none, and creates checking receivers for the map a member misses.
     */
    private static final class GeneratedMaps implements LobbyMaps {
        private final @Nullable MapReference held;
        private final @NotNull GeneratedContents contents;
        private final long maximumLength;
        private final long heldBytes;

        private final @NotNull List<@NotNull CheckingReceiver> receivers;

        private GeneratedMaps(@Nullable MapReference held, @NotNull GeneratedContents contents, long maximumLength, long heldBytes) {
            this.held          = held;
            this.contents      = contents;
            this.maximumLength = maximumLength;
            this.heldBytes     = heldBytes;

            this.receivers = new ArrayList<>();
        }

        @Override
        public boolean hasMap(@NotNull MapReference map) {
            return this.held != null && this.held.isSameMap(map);
        }

        @Override
        public @Nullable TransferSource openMap(@NotNull MapReference map) {
            return this.hasMap(map) ? this.contents : null;
        }

        @Override
        public @NotNull MapReceiver createReceiver(@NotNull MapReference map) {
            CheckingReceiver receiver = new CheckingReceiver(this.contents, this.maximumLength, this.heldBytes);

            this.receivers.add(receiver);

            return receiver;
        }
    }

    private static @NotNull List<@NotNull String> listNames(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    private static @NotNull MapReference createReference(@NotNull String name, @NotNull GeneratedContents contents) throws IOException {
        return new MapReference(name, contents.getSize(), TransferPayload.of(contents).getDigest());
    }


    private final @NotNull InMemoryDatagramNetwork memory;
    private final @NotNull ManualNetworkClock clock;

    private final @NotNull List<@NotNull LanNetwork> networks;
    private final @NotNull List<@NotNull MapExchange<NetworkAddress>> exchanges;

    MapExchangeTest() {
        this.memory = new InMemoryDatagramNetwork();
        this.clock  = new ManualNetworkClock();

        this.networks  = new ArrayList<>();
        this.exchanges = new ArrayList<>();
    }

    @AfterEach
    void close() {
        for (MapExchange<NetworkAddress> exchange : this.exchanges) {
            exchange.close();
        }

        for (LanNetwork network : this.networks) {
            network.close();
        }
    }

    @Test
    void request_should_stream_a_map_larger_than_256_mib_into_the_receiver_and_keep_it() throws IOException {
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, VAST_MAP_LENGTH);
        MapReference vast = createReference("vast plains", contents);
        GeneratedMaps guestMaps = new GeneratedMaps(null, contents, Long.MAX_VALUE, 0L);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(vast, contents, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(guestMaps);

        host.offer(vast);

        Assertions.assertEquals(LobbyMapState.TRANSFERRING, guest.request(this.networks.getFirst().getLocalAddress(), vast));

        this.pollUntil(() -> guest.getProgress() > 0);

        Assertions.assertTrue(guest.getProgress() < RoomMember.COMPLETE_MAP_PROGRESS);

        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        CheckingReceiver receiver = guestMaps.receivers.getFirst();

        Assertions.assertEquals(LobbyMapState.PRESENT, guest.getState());
        Assertions.assertEquals(RoomMember.COMPLETE_MAP_PROGRESS, guest.getProgress());
        Assertions.assertEquals(VAST_MAP_LENGTH, receiver.writtenBytes, "every byte arrives once, as the contents hold it");
        Assertions.assertTrue(receiver.kept);
        Assertions.assertTrue(receiver.closed);
    }

    @Test
    void request_should_resume_after_the_bytes_the_receiver_holds() throws IOException {
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, SMALL_MAP_LENGTH);
        MapReference small = createReference("small plains", contents);
        GeneratedMaps guestMaps = new GeneratedMaps(null, contents, SMALL_MAP_LENGTH, HELD_BYTES);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(small, contents, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(guestMaps);

        host.offer(small);
        guest.request(this.networks.getFirst().getLocalAddress(), small);
        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        CheckingReceiver receiver = guestMaps.receivers.getFirst();

        Assertions.assertEquals(LobbyMapState.PRESENT, guest.getState());
        Assertions.assertEquals(SMALL_MAP_LENGTH - HELD_BYTES, receiver.writtenBytes, "only the missing bytes are written");
        Assertions.assertTrue(receiver.kept);
    }

    @Test
    void request_should_leave_a_map_larger_than_the_receiver_takes_missing() throws IOException {
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, SMALL_MAP_LENGTH);
        MapReference small = createReference("small plains", contents);
        GeneratedMaps guestMaps = new GeneratedMaps(null, contents, SMALL_MAP_LENGTH - 1L, 0L);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(small, contents, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(guestMaps);

        host.offer(small);
        guest.request(this.networks.getFirst().getLocalAddress(), small);

        TransferDownload<NetworkAddress> download = Objects.requireNonNull(guest.findDownload());

        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        CheckingReceiver receiver = guestMaps.receivers.getFirst();

        Assertions.assertEquals(LobbyMapState.MISSING, guest.getState());
        Assertions.assertEquals(TransferFailure.TOO_LARGE, download.findFailure());
        Assertions.assertEquals(0L, receiver.writtenBytes, "no byte is written");
        Assertions.assertFalse(receiver.kept);
        Assertions.assertTrue(receiver.closed);
        Assertions.assertEquals(LobbyMapState.MISSING, guest.request(this.networks.getFirst().getLocalAddress(), small),
                                "a map too large for the receiver is not downloaded again");
        Assertions.assertEquals(1, guestMaps.receivers.size());
    }

    @Test
    void request_should_download_a_missing_map_again_after_the_host_refused_it() throws IOException {
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, SMALL_MAP_LENGTH);
        MapReference small = createReference("small plains", contents);
        GeneratedMaps guestMaps = new GeneratedMaps(null, contents, Long.MAX_VALUE, 0L);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(small, contents, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(guestMaps);
        NetworkAddress hostAddress = this.networks.getFirst().getLocalAddress();

        guest.request(hostAddress, small);

        TransferDownload<NetworkAddress> refused = Objects.requireNonNull(guest.findDownload());

        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        Assertions.assertEquals(LobbyMapState.MISSING, guest.getState(), "the host offers no map yet");
        Assertions.assertEquals(TransferFailure.REFUSED, refused.findFailure());

        host.offer(small);

        Assertions.assertEquals(LobbyMapState.TRANSFERRING, guest.request(hostAddress, small));

        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        Assertions.assertEquals(LobbyMapState.PRESENT, guest.getState());
        Assertions.assertTrue(guestMaps.receivers.getLast().kept);
    }

    @Test
    void request_should_exchange_a_file_of_another_kind_from_its_own_store() throws IOException {
        LobbyFileKind savedGame = LobbyFileKind.of("test:saved-game");
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, SMALL_MAP_LENGTH);
        MapReference save = createReference("first save", contents);
        GeneratedMaps guestSaves = new GeneratedMaps(null, contents, Long.MAX_VALUE, 0L);
        GeneratedMaps guestMaps = new GeneratedMaps(null, contents, Long.MAX_VALUE, 0L);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(null, contents, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(guestMaps);

        host.setStore(savedGame, new GeneratedMaps(save, contents, Long.MAX_VALUE, 0L));
        guest.setStore(savedGame, guestSaves);
        host.offer(savedGame, save);
        guest.request(this.networks.getFirst().getLocalAddress(), savedGame, save);
        this.pollUntil(() -> guest.getState(savedGame) != LobbyMapState.TRANSFERRING);

        Assertions.assertEquals(LobbyMapState.PRESENT, guest.getState(savedGame));
        Assertions.assertEquals(save, guest.findRequestedMap(savedGame));
        Assertions.assertTrue(guestSaves.receivers.getFirst().kept);
        Assertions.assertEquals(LobbyMapState.UNKNOWN, guest.getState(), "the map stays unasked");
        Assertions.assertEquals(List.of(), guestMaps.receivers);
        Assertions.assertThrows(IllegalArgumentException.class, () -> guest.getState(LobbyFileKind.of("test:saved-game")),
                                "kinds are compared by identity");
    }

    @Test
    void request_should_not_keep_contents_without_the_reference_digest() throws IOException {
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, SMALL_MAP_LENGTH);
        GeneratedContents other = new GeneratedContents(OTHER_PATTERN_SEED, SMALL_MAP_LENGTH);
        MapReference small = createReference("small plains", contents);
        GeneratedMaps guestMaps = new GeneratedMaps(null, other, Long.MAX_VALUE, 0L);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(small, other, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(guestMaps);

        host.offer(small);
        guest.request(this.networks.getFirst().getLocalAddress(), small);

        TransferDownload<NetworkAddress> download = Objects.requireNonNull(guest.findDownload());

        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        Assertions.assertEquals(LobbyMapState.MISSING, guest.getState());
        Assertions.assertEquals(TransferFailure.VERIFICATION_FAILED, download.findFailure());
        Assertions.assertFalse(guestMaps.receivers.getFirst().kept);
    }

    @Test
    void request_should_drop_contents_without_the_reference_size() throws IOException {
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, SMALL_MAP_LENGTH);
        MapReference small = createReference("small plains", contents);
        MapReference longer = new MapReference(small.getName(), SMALL_MAP_LENGTH + 1L, small.getDigest());
        GeneratedMaps guestMaps = new GeneratedMaps(null, contents, Long.MAX_VALUE, HELD_BYTES);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(longer, contents, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(guestMaps);

        host.offer(longer);
        guest.request(this.networks.getFirst().getLocalAddress(), longer);
        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        CheckingReceiver receiver = guestMaps.receivers.getFirst();

        Assertions.assertEquals(LobbyMapState.MISSING, guest.getState());
        Assertions.assertEquals(0L, receiver.getLength(), "the held bytes are dropped");
        Assertions.assertFalse(receiver.kept);
        Assertions.assertTrue(receiver.closed);
    }

    @Test
    void request_should_resume_a_cancelled_download_and_drop_the_bytes_of_a_failed_one(@TempDir @NotNull Path folder) throws IOException {
        GeneratedContents contents = new GeneratedContents(PATTERN_SEED, SMALL_MAP_LENGTH);
        GeneratedContents other = new GeneratedContents(OTHER_PATTERN_SEED, SMALL_MAP_LENGTH);
        MapReference small = createReference("small plains", contents);
        MapReference missing = createReference("missing plains", other);
        MapFolders folders = MapFolders.of(List.of(LocalFolder.of(folder)), DOWNLOAD_FOLDER);
        MapExchange<NetworkAddress> host = this.open(new GeneratedMaps(small, other, Long.MAX_VALUE, 0L));
        MapExchange<NetworkAddress> guest = this.open(new FolderLobbyMaps(folders, MAP_EXTENSION));
        NetworkAddress hostAddress = this.networks.getFirst().getLocalAddress();
        LocalFile partial = folders.getPartialFile(HexFormat.of().formatHex(small.getDigest()));

        host.offer(small);
        guest.request(hostAddress, small);
        this.pollUntil(() -> guest.getProgress() > 0);

        Assertions.assertEquals(LobbyMapState.TRANSFERRING, guest.getState());
        Assertions.assertTrue(partial.getSize() > 0L, "the download writes into the partial file");

        guest.request(hostAddress, missing);

        long held = partial.getSize();

        Assertions.assertTrue(held > 0L, "the cancelled download leaves its bytes");

        guest.request(hostAddress, small);

        Assertions.assertEquals(held, partial.getSize(), "the next download resumes after the bytes left behind");

        TransferDownload<NetworkAddress> download = Objects.requireNonNull(guest.findDownload());

        this.pollUntil(() -> guest.getState() != LobbyMapState.TRANSFERRING);

        Assertions.assertEquals(LobbyMapState.MISSING, guest.getState());
        Assertions.assertEquals(TransferFailure.VERIFICATION_FAILED, download.findFailure());
        Assertions.assertEquals(List.of(), listNames(folder.resolve(DOWNLOAD_FOLDER)), "the download that failed the digest deletes its partial file");
    }

    private @NotNull MapExchange<NetworkAddress> open(@NotNull LobbyMaps maps) throws IOException {
        LanNetwork network = new LanNetwork(this.memory.open());
        MapExchange<NetworkAddress> exchange = MapExchange.open(network, this.clock, maps);

        this.networks.add(network);
        this.exchanges.add(exchange);

        return exchange;
    }

    /**
     * Polls every exchange and advances the clock until the condition holds.
     */
    private void pollUntil(@NotNull BooleanSupplier condition) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.getAsBoolean(); round++) {
            for (MapExchange<NetworkAddress> exchange : this.exchanges) {
                exchange.poll();
            }

            this.clock.advance(ROUND_MILLIS);
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the exchanges answer in " + ROUND_LIMIT + " rounds");
    }
}

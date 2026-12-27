package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Tests that the {@link ReplayLibrary} stores replays under names of their recording time, lists them newest recording first, reads them for
 * playback through the format that recognizes them, writes the automatic replay of a live game once per game and on a stall before the end,
 * copies it under a chosen name and forgets the written file when a game starts.
 */
final class ReplayLibraryTest {
    private static final @NotNull String MAGIC = "TESTREP ";
    private static final @NotNull String SEPARATOR = "|";
    private static final @NotNull String CONTENTS = "replay";
    private static final @NotNull String AUTOMATIC_FILE = "replays/last-game.sc4r";

    private static final long OLDER_TIME = 1_700_000_000_000L;
    private static final long NEWER_TIME = OLDER_TIME + 60_000L;

    /**
     * Plays a test replay back; it creates no games.
     */
    private static final class TestPlayback implements GamePlayback {
        private final @NotNull String mapName;

        private TestPlayback(@NotNull String mapName) {
            this.mapName = mapName;
        }

        @Override
        public @NotNull GameSetup getSetup() {
            throw Exceptions.newUnsupportedOperationException("The test playback has no setup.");
        }

        @Override
        public int getEndTick() {
            return 0;
        }
    }

    /**
     * Reads test replays: the magic, the recording time, the separator, then the map name.
     */
    private static class TestFormat implements GameFileFormat<GameFileSummary> {
        @Override
        public @NotNull String getName() {
            return "test replay";
        }

        @Override
        public @NotNull String getFileExtension() {
            return "sc4r";
        }

        @Override
        public boolean matches(byte @NotNull [] contents) {
            return new String(contents, StandardCharsets.UTF_8).startsWith(MAGIC);
        }

        @Override
        public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) {
            String text = new String(contents, StandardCharsets.UTF_8).substring(MAGIC.length());
            int separator = text.indexOf(SEPARATOR);

            return new GameFileSummary(text.substring(separator + 1), 0, List.of(), List.of(), Long.parseLong(text.substring(0, separator)));
        }

        @Override
        public @NotNull GamePlayback readPlayback(byte @NotNull [] contents) {
            return new TestPlayback(this.readSummary(contents).getMapName());
        }
    }

    /**
     * Reads test replays whose summary it cannot read back.
     */
    private static final class UnreadableFormat extends TestFormat {
        @Override
        public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) {
            throw Exceptions.newIllegalArgumentException("The test header is not readable.");
        }
    }

    /**
     * A recording of fixed contents.
     */
    private static final class FixedRecording implements GameRecording {
        private final byte @NotNull [] contents;

        private FixedRecording(long recordingMillis, @NotNull String mapName) {
            this.contents = (MAGIC + recordingMillis + SEPARATOR + mapName).getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        }

        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
        }

        @Override
        public byte @NotNull [] write() {
            return this.contents.clone();
        }
    }

    /**
     * A writer that records the files it wrote and writes a fixed text.
     */
    private static final class RecordingWriter implements ReplayLibrary.ReplayWriter {
        private final @NotNull List<Path> written;

        private RecordingWriter() {
            this.written = new ArrayList<>();
        }

        @Override
        public void write(@NotNull Path file) throws IOException {
            Files.writeString(file, CONTENTS, StandardCharsets.UTF_8);
            this.written.add(file);
        }
    }

    private static @NotNull ReplayLibrary createLibrary(@NotNull Path folder) {
        return new ReplayLibrary(folder, List.of(new TestFormat()));
    }

    @Test
    void store_should_name_replays_by_recording_time_and_list_the_newest_first(@TempDir @NotNull Path folder) throws IOException {
        ReplayLibrary library = createLibrary(folder.resolve("replays"));
        String olderName = ReplayLibrary.createName(Instant.ofEpochMilli(OLDER_TIME));

        String older = library.store(new FixedRecording(OLDER_TIME, "Ford"));
        String newer = library.store(new FixedRecording(NEWER_TIME, "Ridge"));
        String same = library.store(new FixedRecording(OLDER_TIME, "Hollow"));

        Assertions.assertEquals(olderName + ".sc4r", older);
        Assertions.assertEquals(olderName + "-2.sc4r", same, "a stored replay keeps the file of the same name");
        Assertions.assertEquals(library.getFolder().resolve(same), library.getLastWritten());
        Assertions.assertEquals(List.of(newer, same, older),
                                library.list().stream().map(entry -> entry.getPath().getFileName().toString()).toList());

        library.delete(library.list().getFirst());

        Assertions.assertEquals(List.of("Hollow", "Ford"), library.list().stream().map(entry -> entry.getSummary().getMapName()).toList());
    }

    @Test
    void store_should_write_a_replay_whose_header_the_format_cannot_read_back(@TempDir @NotNull Path folder) throws IOException {
        ReplayLibrary library = new ReplayLibrary(folder, List.of(new UnreadableFormat()));

        String name = library.store(new FixedRecording(OLDER_TIME, "Ford"));

        Assertions.assertEquals(folder.resolve(name), library.getLastWritten(), "the replay is stored");
        Assertions.assertArrayEquals(new FixedRecording(OLDER_TIME, "Ford").write(), Files.readAllBytes(folder.resolve(name)));
        Assertions.assertNotEquals(ReplayLibrary.createName(Instant.ofEpochMilli(OLDER_TIME)) + ".sc4r", name, "it is named by the current time");
    }

    @Test
    void read_should_play_back_a_replay_through_the_format_that_recognizes_it(@TempDir @NotNull Path folder) throws IOException {
        ReplayLibrary library = createLibrary(folder);
        Path unknown = folder.resolve("unknown.sc4r");

        String name = library.store(new FixedRecording(OLDER_TIME, "Ford"));
        GamePlayback playback = library.read(folder.resolve(name));

        Assertions.assertEquals("Ford", ((TestPlayback) playback).mapName);

        Files.writeString(unknown, CONTENTS, StandardCharsets.UTF_8);

        Assertions.assertThrows(IOException.class, () -> library.read(unknown), "no format plays the file");
    }

    @Test
    void start_game_should_forget_the_replay_written_last(@TempDir @NotNull Path folder) throws IOException {
        ReplayLibrary library = createLibrary(folder);
        Path file = folder.resolve(AUTOMATIC_FILE);

        library.saveAtEnd(file, new RecordingWriter());

        Assertions.assertEquals(file, library.getLastWritten());

        library.startGame();

        Assertions.assertNull(library.getLastWritten(), "the new game has written no replay yet");

        library.store(new FixedRecording(OLDER_TIME, "Ford"));
        library.startGame();

        Assertions.assertNull(library.getLastWritten());
    }

    @Test
    void save_at_end_should_write_once_per_game(@TempDir @NotNull Path directory) {
        Path file = directory.resolve(AUTOMATIC_FILE);
        RecordingWriter writer = new RecordingWriter();
        ReplayLibrary library = createLibrary(directory);

        library.startGame();
        library.saveAtEnd(file, writer);
        library.saveAtEnd(file, writer);

        Assertions.assertEquals(List.of(file), writer.written, "the folders are created and the second call writes nothing");
        Assertions.assertEquals(file, library.getLastWritten());

        library.startGame();
        library.saveAtEnd(file, writer);

        Assertions.assertEquals(List.of(file, file), writer.written, "the next game writes again");
    }

    @Test
    void save_stalled_should_write_only_before_the_end(@TempDir @NotNull Path directory) {
        Path file = directory.resolve("last-game.sc4r");
        RecordingWriter writer = new RecordingWriter();
        ReplayLibrary library = createLibrary(directory);

        library.startGame();
        library.saveStalled(file, writer);
        library.saveStalled(file, writer);

        Assertions.assertEquals(List.of(file, file), writer.written, "every stall report writes the replay so far");
        Assertions.assertNull(library.getLastWritten(), "a stall save is not the game's written replay");

        library.saveAtEnd(file, writer);
        library.saveStalled(file, writer);

        Assertions.assertEquals(3, writer.written.size(), "no stall save after the end");
    }

    @Test
    void games_without_an_automatic_file_write_nothing(@TempDir @NotNull Path directory) {
        RecordingWriter writer = new RecordingWriter();
        ReplayLibrary library = createLibrary(directory);

        library.startGame();
        library.saveStalled(null, writer);
        library.saveAtEnd(null, writer);

        Assertions.assertTrue(writer.written.isEmpty());
        Assertions.assertNull(library.getLastWritten());
    }

    @Test
    void failed_writes_are_logged_not_thrown(@TempDir @NotNull Path directory) {
        Path file = directory.resolve("last-game.sc4r");
        ReplayLibrary library = createLibrary(directory);

        library.startGame();
        library.saveStalled(file, target -> {
            throw Exceptions.newIOException("Disk full.");
        });
        library.saveAtEnd(file, target -> {
            throw Exceptions.newIOException("Disk full.");
        });

        Assertions.assertNull(library.getLastWritten());
    }

    @Test
    void save_copy_should_copy_a_written_replay_under_the_chosen_name(@TempDir @NotNull Path directory) throws IOException {
        Path written = directory.resolve("last-game.sc4r");
        Path target = directory.resolve("named").resolve("Game.sc4r");

        Assertions.assertFalse(ReplayLibrary.saveCopy(null, target));
        Assertions.assertFalse(ReplayLibrary.saveCopy(written, target), "no replay was written");

        Files.writeString(written, CONTENTS, StandardCharsets.UTF_8);

        Assertions.assertTrue(ReplayLibrary.saveCopy(written, target));
        Assertions.assertEquals(CONTENTS, Files.readString(target, StandardCharsets.UTF_8));
        Assertions.assertTrue(ReplayLibrary.saveCopy(written, written), "the same file is kept");
    }
}

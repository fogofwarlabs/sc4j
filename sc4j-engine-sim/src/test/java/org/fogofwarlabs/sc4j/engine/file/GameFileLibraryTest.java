package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayGameScenario;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Tests how a {@link GameFileLibrary} names, lists, renames and reads the replays and saved games of its folder.
 */
final class GameFileLibraryTest {
    private static final long RECORDING_MILLIS = 1_798_000_000_000L;
    private static final long LATER_RECORDING_MILLIS = RECORDING_MILLIS + 60_000L;
    private static final int TICK_COUNT = 50;
    private static final int BROKEN_LENGTH = 40;

    private static final @NotNull String REPLAY_ENDING = "." + EngineReplayFormat.FILE_EXTENSION;
    private static final @NotNull String SAVE_ENDING = "." + EngineSaveFormat.FILE_EXTENSION;

    private static @NotNull List<@NotNull String> listNames(@NotNull GameFileLibrary library) throws IOException {
        return library.list().stream().map(entry -> entry.getFile().getName()).toList();
    }

    private static @NotNull GameFileStart createStart(@NotNull Game game, long recordingMillis) {
        return new GameFileStart.Builder(game).addMember("Mina", game.getPlayer(ReplayGameScenario.SCOUT_SLOT))
                                              .addMember("Watcher", null)
                                              .setRecordingMillis(recordingMillis)
                                              .build();
    }

    private final @NotNull ReplayGameScenario scenario;
    private final @NotNull EngineReplayFormat replayFormat;
    private final @NotNull EngineSaveFormat saveFormat;

    @TempDir
    private Path root;
    private Path folder;
    private GameFileLibrary library;

    GameFileLibraryTest() throws IOException {
        this.scenario     = new ReplayGameScenario();
        this.replayFormat = this.scenario.createFormat(ReplayGameScenario.createIdentity("1.0.0", 1));
        this.saveFormat   = new EngineSaveFormat(ReplayGameScenario.createIdentity("1.0.0", 1), this.scenario.getSetupCodec());
    }

    @BeforeEach
    void createLibrary() {
        this.folder  = this.root.resolve("games");
        this.library = new GameFileLibrary(LocalFolder.of(this.folder), List.of(this.replayFormat, this.saveFormat));
    }

    @Test
    void store_should_name_a_file_by_its_recording_time_and_number_a_taken_name() throws IOException {
        byte[] contents = this.recordGame(RECORDING_MILLIS);
        String name = GameFileLibrary.createName(Instant.ofEpochMilli(RECORDING_MILLIS));

        Assertions.assertEquals(List.of(), this.library.list(), "a missing folder holds no games");
        Assertions.assertEquals(name + REPLAY_ENDING, this.library.store(contents).getName());
        Assertions.assertEquals(name + "-2" + REPLAY_ENDING, this.library.store(contents).getName());
        Assertions.assertEquals(2, this.library.list().size());
    }

    @Test
    void store_should_name_a_game_without_a_readable_header_by_the_current_time() throws IOException {
        byte[] contents = Arrays.copyOf(this.recordGame(RECORDING_MILLIS), BROKEN_LENGTH);
        String before = GameFileLibrary.createName(Instant.now());

        LocalFile file = this.library.store(contents);

        String after = GameFileLibrary.createName(Instant.now());

        Assertions.assertArrayEquals(contents, file.readAllBytes());
        Assertions.assertTrue(file.getName().compareTo(before + REPLAY_ENDING) >= 0, file.getName());
        Assertions.assertTrue(file.getName().compareTo(after + REPLAY_ENDING) <= 0, file.getName());
    }

    @Test
    void store_should_replace_the_file_of_a_chosen_name() throws IOException {
        this.library.store(this.recordGame(RECORDING_MILLIS), "best");

        byte[] later = this.recordGame(LATER_RECORDING_MILLIS);
        LocalFile file = this.library.store(later, "best");

        Assertions.assertEquals("best" + REPLAY_ENDING, file.getName());
        Assertions.assertArrayEquals(later, file.readAllBytes());
        Assertions.assertEquals(List.of(file.getName()), listNames(this.library));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "../out", "sub/game", "sub\\game", "a:b", "C:\\game"})
    void store_and_rename_should_refuse_a_name_outside_the_folder(@NotNull String name) throws IOException {
        byte[] contents = this.recordGame(RECORDING_MILLIS);

        this.library.store(contents, "game");

        GameFileEntry entry = this.library.list().getFirst();

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.library.store(contents, name));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.library.rename(entry, name));
        Assertions.assertEquals(List.of("game" + REPLAY_ENDING), listNames(this.library));
    }

    @Test
    void store_should_refuse_contents_no_format_recognizes() {
        byte[] foreign = {1, 2, 3};

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.library.store(foreign));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.library.store(foreign, "foreign"));
        Assertions.assertFalse(Files.exists(this.folder));
    }

    @Test
    void list_should_order_the_games_by_recording_time_and_leave_out_foreign_and_broken_files() throws IOException {
        byte[] contents = this.recordGame(RECORDING_MILLIS);

        this.library.store(contents, "b");
        this.library.store(contents, "a");
        this.library.store(this.recordGame(LATER_RECORDING_MILLIS), "later");
        Files.writeString(this.folder.resolve("notes.txt"), "no game");
        Files.write(this.folder.resolve("broken" + REPLAY_ENDING), Arrays.copyOf(contents, BROKEN_LENGTH));

        Assertions.assertEquals(List.of("later" + REPLAY_ENDING, "a" + REPLAY_ENDING, "b" + REPLAY_ENDING), listNames(this.library));
    }

    @Test
    void list_should_leave_out_a_file_that_is_removed_meanwhile() throws IOException {
        LocalFile earlier = this.library.store(this.recordGame(RECORDING_MILLIS), "earlier");
        LocalFile later = this.library.store(this.recordGame(LATER_RECORDING_MILLIS), "later");
        GameFileLibrary removing = new GameFileLibrary(LocalFolder.of(this.folder), List.of(new RemovingFormat(this.replayFormat, earlier, later)));

        Assertions.assertEquals(1, removing.list().size());
    }

    @Test
    void the_summary_of_an_entry_should_name_the_members_by_slot() throws IOException {
        this.library.store(this.recordGame(RECORDING_MILLIS));

        GameFileEntry entry = this.library.list().getFirst();
        GameFileSummary summary = entry.getSummary();

        Assertions.assertEquals(TICK_COUNT, summary.getTick());
        Assertions.assertEquals(Instant.ofEpochMilli(RECORDING_MILLIS), entry.getRecordingTime());
        Assertions.assertEquals(List.of("Mina", "Watcher"), summary.getMembers().stream().map(GameFileSummary.Member::getName).toList());
        Assertions.assertEquals("Mina", summary.findMemberName(ReplayGameScenario.SCOUT_SLOT));
        Assertions.assertNull(summary.findMemberName(0), "a computer player has no member");
        Assertions.assertNull(summary.findMemberName(99));
    }

    @Test
    void rename_should_keep_the_ending_and_refuse_a_taken_name() throws IOException {
        byte[] contents = this.recordGame(RECORDING_MILLIS);

        this.library.store(contents, "first");
        this.library.store(contents, "second");

        GameFileEntry second = this.library.list().getLast();

        Assertions.assertThrows(IOException.class, () -> this.library.rename(second, "first"));
        Assertions.assertEquals("second" + REPLAY_ENDING, this.library.rename(second, "second").getFile().getName());

        GameFileEntry renamed = this.library.rename(second, "third");

        Assertions.assertEquals("third" + REPLAY_ENDING, renamed.getFile().getName());
        Assertions.assertSame(second.getSummary(), renamed.getSummary());
        Assertions.assertEquals(List.of("first" + REPLAY_ENDING, "third" + REPLAY_ENDING), listNames(this.library));
    }

    @Test
    void rename_should_change_the_case_of_a_name() throws IOException {
        this.library.store(this.recordGame(RECORDING_MILLIS), "game");
        this.library.rename(this.library.list().getFirst(), "Game");

        Assertions.assertEquals(List.of("Game" + REPLAY_ENDING), listNames(this.library));
    }

    @Test
    void a_stored_replay_and_a_stored_save_should_be_read_by_their_formats() throws IOException {
        Game game = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        GameFileLibrary saves = new GameFileLibrary(LocalFolder.of(this.folder), List.of(this.saveFormat, this.replayFormat));
        LocalFile replay = this.library.store(this.recordGame(RECORDING_MILLIS), "game");
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();
        }

        LocalFile save = saves.store(saves.writeSave(createStart(game, LATER_RECORDING_MILLIS)), "game");
        GameFileSummary summary = saves.list().getFirst().getSummary();

        Assertions.assertEquals("game" + SAVE_ENDING, save.getName());
        Assertions.assertEquals(LATER_RECORDING_MILLIS, summary.getRecordingMillis());
        Assertions.assertEquals(TICK_COUNT, summary.getTick());
        Assertions.assertEquals("Mina", summary.findMemberName(ReplayGameScenario.SCOUT_SLOT));
        Assertions.assertEquals(TICK_COUNT, this.library.readPlayback(replay).getEndTick());
        Assertions.assertEquals(game.computeStateHash(), this.library.readSave(save).createGame(this.scenario::createGame).computeStateHash());
        Assertions.assertThrows(IOException.class, () -> this.library.readPlayback(save));
        Assertions.assertThrows(IOException.class, () -> this.library.readSave(replay));
    }

    @Test
    void write_save_should_refuse_a_library_whose_first_format_saves_no_games() {
        GameFileStart start = createStart(this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED)), RECORDING_MILLIS);
        GameFileLibrary empty = new GameFileLibrary(LocalFolder.of(this.folder), List.of());

        Assertions.assertThrows(IllegalStateException.class, () -> this.library.writeSave(start));
        Assertions.assertThrows(IllegalStateException.class, () -> empty.writeSave(start));
    }

    @Test
    void find_entry_should_ask_for_a_file_outside_the_mod_folder_only() throws IOException {
        byte[] contents = this.recordGame(RECORDING_MILLIS);
        PermissionStore store = new PermissionStore(this.folder, permissions -> CompletableFuture.completedFuture(List.of()), Runnable::run);
        GameFileLibrary confined = new GameFileLibrary(LocalFolder.of(this.folder, store), List.of(this.replayFormat));
        LocalFile inside = confined.store(contents, "inside");
        LocalFile outside = LocalFile.of(Files.write(this.root.resolve("outside" + REPLAY_ENDING), contents), store);

        Assertions.assertNotNull(confined.findEntry(inside));
        Assertions.assertThrows(PermissionDeniedException.class, () -> confined.findEntry(outside));
    }

    /**
     * Records {@link #TICK_COUNT} ticks of the skirmish game with two members.
     */
    private byte @NotNull [] recordGame(long recordingMillis) throws IOException {
        Game game = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        GameRecording recording = this.replayFormat.createRecording(createStart(game, recordingMillis), ReplayGameScenario.CHECKPOINT_INTERVAL);
        Simulation simulation = new Simulation(game);

        simulation.setRecorder(recording);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();
        }

        return recording.write();
    }


    /**
     * Removes one of two files while the other one is read, whichever is listed first.
     */
    private static final class RemovingFormat implements GameFileFormat<GameFileSummary> {
        private final @NotNull EngineReplayFormat format;
        private final @NotNull LocalFile earlier;
        private final @NotNull LocalFile later;

        private RemovingFormat(@NotNull EngineReplayFormat format, @NotNull LocalFile earlier, @NotNull LocalFile later) {
            this.format  = format;
            this.earlier = earlier;
            this.later   = later;
        }

        @Override
        public @NotNull String getName() {
            return this.format.getName();
        }

        @Override
        public @NotNull String getFileExtension() {
            return this.format.getFileExtension();
        }

        @Override
        public boolean matches(byte @NotNull [] contents) {
            return this.format.matches(contents);
        }

        @Override
        public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) throws IOException {
            GameFileSummary summary = this.format.readSummary(contents);
            LocalFile other = summary.getRecordingMillis() == RECORDING_MILLIS ? this.later : this.earlier;

            other.delete();

            return summary;
        }
    }
}

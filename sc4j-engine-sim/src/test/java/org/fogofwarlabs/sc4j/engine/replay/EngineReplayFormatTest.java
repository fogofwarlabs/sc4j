package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.*;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.DepartureCommand;
import org.fogofwarlabs.sc4j.engine.session.DepartureCommandType;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests that the {@link EngineReplayFormat} writes and reads a recorded game with its session members, recording time and departures and
 * refuses foreign, damaged or newer files.
 */
final class EngineReplayFormatTest {
    private static final int TICK_COUNT = 700;
    private static final int TRUNCATED_BYTES = 9;
    private static final int FORMAT_VERSION_OFFSET = 5;
    private static final long RECORDING_MILLIS = 1_798_000_000_000L;

    /**
     * Keeps every command handed over, as its player and its type id.
     */
    private static final class CommandLog implements CommandSink {
        private final @NotNull List<@NotNull String> lines;

        private CommandLog() {
            this.lines = new ArrayList<>();
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.lines.add(player + " " + type.getId());
        }
    }

    private final @NotNull ReplayGameScenario scenario;
    private final @NotNull EngineReplayFormat format;

    EngineReplayFormatTest() throws IOException {
        this.scenario = new ReplayGameScenario();
        this.format   = this.scenario.createFormat(ReplayGameScenario.createIdentity("1.0.0", 1));
    }

    @Test
    void read_should_return_the_replay_that_write_wrote() throws IOException {
        EngineReplay recorded = this.scenario.record(this.format, TICK_COUNT, new ArrayList<>());
        byte[] contents = this.format.write(recorded);
        EngineReplay read = this.format.read(contents);
        GameSetup setup = read.getSetup();

        Assertions.assertEquals(this.format.getIdentity(), read.getIdentity());
        Assertions.assertEquals(recorded.getSetup().getPlayers(), setup.getPlayers());
        Assertions.assertEquals(ReplayGameScenario.SEED, setup.getSeed());
        Assertions.assertEquals(recorded.getSetup().getMap().getName(), setup.getMap().getName());
        Assertions.assertArrayEquals(recorded.getSetup().getMap().getDigest(), setup.getMap().getDigest());
        Assertions.assertEquals(0, read.getStartTick());
        Assertions.assertNull(read.getStartSnapshot(), "a game recorded from its first tick has no start snapshot");
        Assertions.assertEquals(TICK_COUNT, read.getEndTick());
        Assertions.assertEquals(ReplayGameScenario.ORDER_TICKS.length, read.getCommandCount());
        Assertions.assertEquals((TICK_COUNT - 1) / ReplayGameScenario.CHECKPOINT_INTERVAL, read.getCheckpointCount());
        Assertions.assertArrayEquals(contents, this.format.write(read));
    }

    @Test
    void read_should_return_a_recorded_departure_as_a_command_of_its_player() throws IOException {
        Game game = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        Player person = game.getPlayer(ReplayGameScenario.SCOUT_SLOT);
        ReplayRecorder recorder = this.format.createRecorder(game, ReplayGameScenario.CHECKPOINT_INTERVAL);
        CommandLog log = new CommandLog();

        recorder.recordTick(0, game::computeStateHash);
        recorder.submit(person, DepartureCommandType.INSTANCE, DepartureCommand.INSTANCE);

        EngineReplay read = this.format.read(this.format.write(recorder.createReplay()));

        read.createInputs().submitInputs(game, 0, log);

        Assertions.assertEquals(1, read.getCommandCount());
        Assertions.assertEquals(List.of(person + " " + DepartureCommandType.ID), log.lines);
    }

    @Test
    void a_recording_of_the_file_format_plays_back_through_the_format() throws IOException {
        GameFileFormat<?> fileFormat = this.format;
        Game recordedGame = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        Simulation recording = new Simulation(recordedGame);
        GameRecording recorder = fileFormat.createRecording(RecordingStart.of(recordedGame), ReplayGameScenario.CHECKPOINT_INTERVAL);

        Assertions.assertNotNull(recorder);

        recording.setRecorder(recorder);

        while (recording.getTick() < TICK_COUNT) {
            recording.tick();
        }

        GamePlayback playback = fileFormat.readPlayback(recorder.write());

        Assertions.assertNotNull(playback);

        Game playedGame = this.scenario.createGame(playback.getSetup());
        PlaybackInputs inputs = playback.createInputs();

        playback.restoreStart(playedGame);

        ReplayPlayer player = new ReplayPlayer(playedGame, inputs, playback.getEndTick());

        while (player.runTick()) {
            Assertions.assertTrue(playedGame.getClock().getTick() <= TICK_COUNT);
        }

        Assertions.assertEquals(TICK_COUNT, playback.getEndTick());
        Assertions.assertEquals(0, inputs.getMismatchCount());
        Assertions.assertEquals(recordedGame.computeStateHash(), playedGame.computeStateHash());
    }

    @Test
    void the_summary_holds_the_members_and_the_recording_time_of_the_recording_start() throws IOException {
        Game recordedGame = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        PlayerSlot firstSlot = GameFileSummary.findPlayingSlots(recordedGame.getSetup().getPlayers()).getFirst();
        RecordingStart start = new RecordingStart.Builder(recordedGame).addMember("first", recordedGame.getPlayer(firstSlot.getSlotIndex()))
                                                                       .addMember("watcher", null)
                                                                       .setRecordingMillis(RECORDING_MILLIS)
                                                                       .build();
        GameRecording recording = this.format.createRecording(start, ReplayGameScenario.CHECKPOINT_INTERVAL);
        byte[] contents = recording.write();
        GameFileSummary summary = this.format.readSummary(contents);
        EngineReplay read = this.format.read(contents);
        byte[] untimed = this.format.write(this.format.createRecorder(recordedGame, ReplayGameScenario.CHECKPOINT_INTERVAL).createReplay());

        Assertions.assertEquals(List.of(new GameFileSummary.Member("first", firstSlot), new GameFileSummary.Member("watcher", null)),
                                summary.getMembers());
        Assertions.assertEquals(RECORDING_MILLIS, summary.getRecordingMillis());
        Assertions.assertEquals(RECORDING_MILLIS, read.getRecordingMillis());
        Assertions.assertEquals(summary.getMembers(), read.getMembers());
        Assertions.assertTrue(read.getMembers().get(1).isObserver());
        Assertions.assertArrayEquals(contents, this.format.write(read));
        Assertions.assertEquals(List.of(), this.format.readSummary(untimed).getMembers(), "a game without session has no members");
        Assertions.assertEquals(GameFileSummary.NO_RECORDING_TIME, this.format.readSummary(untimed).getRecordingMillis(),
                                "a recorder of a game alone records no time");
    }

    @Test
    void read_summary_should_return_the_map_length_and_the_playing_slots_of_the_replay() throws IOException {
        EngineReplay recorded = this.scenario.record(this.format, TICK_COUNT, new ArrayList<>());
        byte[] contents = this.format.write(recorded);
        GameFileSummary summary = this.format.readSummary(contents);
        List<PlayerSlot> playing = recorded.getSetup().getPlayers().stream()
                                           .filter(slot -> slot.getControllerKind() != ControllerKind.NEUTRAL &&
                                                           slot.getControllerKind() != ControllerKind.OBSERVER)
                                           .toList();

        Assertions.assertTrue(this.format.matches(contents));
        Assertions.assertFalse(this.format.matches("not a replay at all".getBytes(StandardCharsets.US_ASCII)));
        Assertions.assertEquals(EngineReplayFormat.FILE_EXTENSION, this.format.getFileExtension());
        Assertions.assertEquals(recorded.getSetup().getMap().getName(), summary.getMapName());
        Assertions.assertEquals(TICK_COUNT, summary.getTick());
        Assertions.assertEquals(playing, summary.getPlayers(), "the neutral slot is no player of the list");
        Assertions.assertEquals(playing.size(), summary.getPlayerCount());
    }

    @Test
    void read_should_refuse_a_replay_of_another_mod_identity_with_the_differing_part() {
        byte[] contents = this.format.write(this.scenario.record(this.format, 1, new ArrayList<>()));
        SessionIdentity newer = ReplayGameScenario.createIdentity("1.0.1", 1);
        SessionIdentity changed = ReplayGameScenario.createIdentity("1.0.0", 2);

        SessionIdentityException version = Assertions.assertThrows(SessionIdentityException.class,
                                                                   () -> this.scenario.createFormat(newer).read(contents));
        SessionIdentityException content = Assertions.assertThrows(SessionIdentityException.class,
                                                                   () -> this.scenario.createFormat(changed).read(contents));

        Assertions.assertEquals(SessionIdentityMismatch.MOD_VERSION, version.getMismatch());
        Assertions.assertEquals(this.format.getIdentity(), version.getRecordedIdentity());
        Assertions.assertTrue(version.getMessage().endsWith("in its mod version."), version.getMessage());
        Assertions.assertEquals(SessionIdentityMismatch.MOD_CONTENT, content.getMismatch());
    }

    @Test
    void read_summary_should_summarize_a_replay_of_another_mod_identity_with_the_differing_part() throws IOException {
        byte[] contents = this.format.write(this.scenario.record(this.format, TICK_COUNT, new ArrayList<>()));
        EngineReplayFormat newer = this.scenario.createFormat(ReplayGameScenario.createIdentity("1.0.1", 1));

        GameFileSummary summary = newer.readSummary(contents);

        Assertions.assertEquals(SessionIdentityMismatch.MOD_VERSION, summary.findMismatch(), "the replay shows as another version");
        Assertions.assertEquals(TICK_COUNT, summary.getTick());
        Assertions.assertNull(this.format.readSummary(contents).findMismatch(), "the recording identity reads no mismatch");
    }

    @Test
    void read_should_refuse_a_truncated_damaged_foreign_or_newer_file_with_a_clear_error() {
        byte[] contents = this.format.write(this.scenario.record(this.format, TICK_COUNT, new ArrayList<>()));
        byte[] damaged = contents.clone();
        byte[] newer = contents.clone();

        damaged[contents.length / 2] ^= 1;
        newer[FORMAT_VERSION_OFFSET]++;

        this.assertRefused(Arrays.copyOf(contents, contents.length - TRUNCATED_BYTES), "The engine replay is truncated or damaged");
        this.assertRefused(damaged, "The engine replay is truncated or damaged");
        this.assertRefused("not a replay at all".getBytes(StandardCharsets.US_ASCII), "The file is not an engine replay.");
        this.assertRefused(new byte[0], "The file is not an engine replay.");
        this.assertRefused(newer, "The engine replay has the format version 2; this engine reads version 1.");
    }

    private void assertRefused(byte @NotNull [] contents, @NotNull String message) {
        IOException exception = Assertions.assertThrows(IOException.class, () -> this.format.read(contents));

        Assertions.assertFalse(exception instanceof SessionIdentityException, exception.getMessage());
        Assertions.assertTrue(exception.getMessage().startsWith(message), exception.getMessage());
    }
}

package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.engine.file.*;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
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
 * Tests the engine replay format: a recorded skirmish game survives it with its identity, setup, end tick, commands and checkpoints, its
 * summary names its map, length and players, a replay of another mod identity is refused with the differing part as its reason, and a
 * truncated, damaged, foreign or newer file is refused with an error that says so.
 */
final class EngineReplayFormatTest {
    private static final int TICK_COUNT = 700;
    private static final int TRUNCATED_BYTES = 9;
    private static final int FORMAT_VERSION_OFFSET = 5;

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

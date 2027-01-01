package org.fogofwarlabs.sc4j.engine.save;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileStart;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.SavedGame;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.replay.ReplayGameScenario;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Tests the engine save format with an engine-only skirmish game: a game saved to a file and loaded into a new game, also through the file
 * format's save hooks, reaches the saved game's state hash in every later tick, and a saved game of another mod identity, a truncated, damaged
 * or foreign file and a newer format version are refused.
 */
final class EngineSaveFormatTest {
    private static final int SAVE_TICK = 700;
    private static final int LATER_TICK_COUNT = 800;
    private static final int TRUNCATED_BYTES = 7;
    private static final int FORMAT_VERSION_OFFSET = 5;

    private static long @NotNull [] runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);
        long[] hashes = new long[count];

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
            hashes[tick] = game.computeStateHash();
        }

        return hashes;
    }


    private final @NotNull ReplayGameScenario scenario;
    private final @NotNull EngineSaveFormat format;

    EngineSaveFormatTest() throws IOException {
        this.scenario = new ReplayGameScenario();
        this.format   = new EngineSaveFormat(ReplayGameScenario.createIdentity("1.0.0", 1), this.scenario.getSetupCodec());
    }

    @Test
    void saved_skirmish_loaded_from_its_file_reaches_the_saved_game_state_hash_every_later_tick() throws IOException {
        Game saved = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));

        runTicks(saved, SAVE_TICK);

        byte[] contents = this.format.write(this.format.createSave(GameFileStart.of(saved)));
        long[] expected = runTicks(saved, LATER_TICK_COUNT);
        EngineSave loaded = this.format.read(contents);
        GameFileSummary summary = this.format.readSummary(contents);
        Game resumed = this.scenario.createGame(loaded.getSetup());

        loaded.restore(resumed);

        Assertions.assertTrue(this.format.matches(contents));
        Assertions.assertEquals(EngineSaveFormat.FILE_EXTENSION, this.format.getFileExtension());
        Assertions.assertEquals(saved.getSetup().getMap().getName(), summary.getMapName());
        Assertions.assertEquals(SAVE_TICK, summary.getTick());
        Assertions.assertEquals(GameFileSummary.findPlayingSlots(saved.getSetup().getPlayers()), summary.getPlayers());
        Assertions.assertEquals(ReplayGameScenario.SEED, loaded.getSetup().getSeed());
        Assertions.assertEquals(SAVE_TICK, resumed.getClock().getGameTime());
        Assertions.assertArrayEquals(expected, runTicks(resumed, LATER_TICK_COUNT));
    }

    @Test
    void game_saved_through_the_format_hooks_reaches_the_saved_state_hash_every_later_tick() throws IOException {
        GameFileFormat<?> hooks = this.format;
        Game saved = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));

        runTicks(saved, SAVE_TICK);

        byte[] contents = hooks.writeSave(GameFileStart.of(saved));

        Assertions.assertNotNull(contents);

        long[] expected = runTicks(saved, LATER_TICK_COUNT);
        SavedGame loaded = hooks.readSave(contents);

        Assertions.assertNotNull(loaded);

        Game resumed = loaded.createGame(this.scenario::createGame);

        Assertions.assertEquals(SAVE_TICK, resumed.getClock().getTick());
        Assertions.assertArrayEquals(expected, runTicks(resumed, LATER_TICK_COUNT));
    }

    @Test
    void read_should_refuse_a_saved_game_of_another_mod_identity_with_the_differing_part() {
        Game saved = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        byte[] contents = this.format.write(this.format.createSave(GameFileStart.of(saved)));
        EngineSaveFormat newer = new EngineSaveFormat(ReplayGameScenario.createIdentity("1.0.1", 1), this.scenario.getSetupCodec());
        SessionIdentity changedIdentity = ReplayGameScenario.createIdentity("1.0.0", 2);
        EngineSaveFormat changed = new EngineSaveFormat(changedIdentity, this.scenario.getSetupCodec());

        SessionIdentityException version = Assertions.assertThrows(SessionIdentityException.class, () -> newer.read(contents));
        SessionIdentityException content = Assertions.assertThrows(SessionIdentityException.class, () -> changed.read(contents));

        Assertions.assertEquals(SessionIdentityMismatch.MOD_VERSION, version.getMismatch());
        Assertions.assertEquals(this.format.getIdentity(), version.getRecordedIdentity());
        Assertions.assertTrue(version.getMessage().startsWith("The saved game was written by "), version.getMessage());
        Assertions.assertEquals(SessionIdentityMismatch.MOD_CONTENT, content.getMismatch());
    }

    @Test
    void read_summary_should_summarize_a_saved_game_of_another_mod_identity_with_the_differing_part() throws IOException {
        Game saved = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        byte[] contents = this.format.write(this.format.createSave(GameFileStart.of(saved)));
        EngineSaveFormat changed = new EngineSaveFormat(ReplayGameScenario.createIdentity("1.0.0", 2), this.scenario.getSetupCodec());

        GameFileSummary summary = changed.readSummary(contents);

        Assertions.assertEquals(SessionIdentityMismatch.MOD_CONTENT, summary.findMismatch());
        Assertions.assertEquals(this.format.readSummary(contents).getMapName(), summary.getMapName());
        Assertions.assertNull(this.format.readSummary(contents).findMismatch(), "the saving identity reads no mismatch");
    }

    @Test
    void read_should_refuse_a_truncated_damaged_foreign_or_newer_file_with_a_clear_error() {
        Game saved = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));

        runTicks(saved, SAVE_TICK);

        byte[] contents = this.format.write(this.format.createSave(GameFileStart.of(saved)));
        byte[] damaged = contents.clone();
        byte[] newer = contents.clone();

        damaged[contents.length / 2] ^= 1;
        newer[FORMAT_VERSION_OFFSET]++;

        this.assertRefused(Arrays.copyOf(contents, contents.length - TRUNCATED_BYTES), "The engine saved game is truncated or damaged");
        this.assertRefused(damaged, "The engine saved game is truncated or damaged");
        this.assertRefused("not a saved game".getBytes(StandardCharsets.US_ASCII), "The file is not an engine saved game.");
        this.assertRefused(new byte[0], "The file is not an engine saved game.");
        this.assertRefused(newer, "The engine saved game has the format version 2; this engine reads version 1.");
        Assertions.assertFalse(this.format.matches("SC4R engine replay".getBytes(StandardCharsets.US_ASCII)));
    }

    private void assertRefused(byte @NotNull [] contents, @NotNull String message) {
        IOException exception = Assertions.assertThrows(IOException.class, () -> this.format.read(contents));

        Assertions.assertFalse(exception instanceof SessionIdentityException, exception.getMessage());
        Assertions.assertTrue(exception.getMessage().startsWith(message), exception.getMessage());
    }
}

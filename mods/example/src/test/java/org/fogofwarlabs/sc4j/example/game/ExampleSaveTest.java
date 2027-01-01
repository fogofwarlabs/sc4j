package org.fogofwarlabs.sc4j.example.game;

import org.fogofwarlabs.sc4j.engine.file.GameFileStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.save.EngineSave;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that an example game saved in the engine save format and loaded into a new game goes on with the same state hash after every tick as
 * the game that was saved.
 */
final class ExampleSaveTest {
    private static final long SEED = 0x5C4A_2026_1219L;

    private static final int SAVE_TICK = 900;
    private static final int LATER_TICK_COUNT = 900;

    private static long @NotNull [] runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);
        long[] hashes = new long[count];

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
            hashes[tick] = game.computeStateHash();
        }

        return hashes;
    }


    @Test
    void a_saved_game_loaded_into_a_new_game_goes_on_with_the_same_state_every_tick() throws IOException, ManifestException {
        try (ExampleGameScenario scenario = new ExampleGameScenario()) {
            EngineSaveFormat format = new EngineSaveFormat(ExampleGameScenario.createIdentity(), scenario.getContent().createSetupCodec());
            Game saved = scenario.getGames().createGame(scenario.createSetup(SEED));

            runTicks(saved, SAVE_TICK);

            byte[] contents = format.write(format.createSave(GameFileStart.of(saved)));
            long[] expected = runTicks(saved, LATER_TICK_COUNT);
            EngineSave loaded = format.read(contents);
            Game resumed = scenario.getGames().createGame(loaded.getSetup());

            loaded.restore(resumed);

            Assertions.assertEquals(SAVE_TICK, resumed.getClock().getGameTime());
            Assertions.assertArrayEquals(expected, runTicks(resumed, LATER_TICK_COUNT));
        }
    }
}

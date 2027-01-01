package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that a local game scene closes the game it created when the session of the game cannot be created.
 */
final class LocalGameSceneTest {
    private static final int MAP_TILES = 16;

    /**
     * Counts how often its game is closed.
     */
    private static final class ClosingSystem implements GameSystem, AutoCloseable {
        private static final @NotNull SystemKey<ClosingSystem> KEY = SystemKey.of("test.closing", ClosingSystem.class);

        private int closeCount;

        private ClosingSystem() {
            this.closeCount = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            // Only the close of the game counts.
        }

        @Override
        public void close() {
            this.closeCount++;
        }
    }

    /**
     * Creates the skirmish games with a system that shows whether they are closed.
     */
    private static final class ClosingGames implements ModGames {
        private final @NotNull ModGames games;
        private final @NotNull GameDefinition definition;

        private ClosingGames(@NotNull GameSceneScenario scenario, @NotNull ClosingSystem system) {
            this.games      = scenario.getStandard().getGames();
            this.definition = scenario.getContent()
                                      .createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                      .useSystem(ClosingSystem.KEY, context -> system)
                                      .build();
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return this.games.getMaps();
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            return this.games.getLobbyMaps();
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            return this.games.getSetupCodec();
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return this.games.getCommands();
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
            return this.games.createSetup(map, seed);
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            return Game.create(this.definition, setup);
        }
    }

    /**
     * Creates no session for its game.
     */
    private static final class FailingScene extends LocalGameScene {
        private FailingScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
            super(standard, setup);
        }

        @Override
        protected @NotNull GameSession createSession(@NotNull SceneClient context, @NotNull Game game) {
            throw Exceptions.newIllegalStateException("The session fails.");
        }

        @Override
        protected void onDecided(@NotNull Game game, @NotNull String replay) {
            Assertions.fail("a game without session is not decided");
        }
    }


    @Test
    void open_should_close_the_game_whose_session_fails(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            ClosingSystem system = new ClosingSystem();
            StandardClient standard = new StandardClient(scenario.getClient(), new ClosingGames(scenario, system), scenario.getLook());
            LocalGameScene scene = new FailingScene(standard, scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT));

            Assertions.assertThrows(IllegalStateException.class, () -> scene.open(scenario.getClient()));
            Assertions.assertEquals(1, system.closeCount);
            Assertions.assertNull(scene.findGame());
        }
    }
}

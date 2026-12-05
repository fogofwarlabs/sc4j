package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that the engine default game setup starts no game for a mod without maps.
 */
final class SkirmishSetupSceneTest {
    /**
     * Offers no maps and creates no games.
     */
    private static final class MaplessGames implements ModGames {
        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of();
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            throw Exceptions.newUnsupportedOperationException("The test games have no lobby maps.");
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            throw Exceptions.newUnsupportedOperationException("The test games have no setup codec.");
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            throw Exceptions.newUnsupportedOperationException("The test games create no game.");
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            throw Exceptions.newUnsupportedOperationException("The test games have no commands.");
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
            throw Exceptions.newUnsupportedOperationException("The test games create no setup.");
        }
    }

    /**
     * Looks like the default scenes with one font.
     */
    private static final class FontLook implements ClientLook {
        private final @NotNull Font font;

        private FontLook(@NotNull Font font) {
            this.font = font;
        }

        @Override
        public @NotNull Font getFont() {
            return this.font;
        }

        @Override
        public void close() {
            // The test closes the font.
        }
    }

    @Test
    void skirmish_setup_scene_starts_no_game_without_maps(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             BitmapFont font = ClientLaunchScenario.createFont(canvas);
             SceneClient client = ClientLaunchScenario.createClient(host, canvas);
             StandardClient standard = new StandardClient(client, new MaplessGames(), new FontLook(font))) {
            SkirmishSetupScene scene = new SkirmishSetupScene(standard);

            client.start(started -> scene);
            client.runFrame(0, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));

            Assertions.assertNull(client.getScenes().getPendingScene());
            Assertions.assertSame(scene, client.getScenes().getScene());
        }
    }
}

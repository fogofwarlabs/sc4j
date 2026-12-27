package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the engine default scenes offscreen: boots a test mod, by default one without content, in a folder and opens an offscreen client with
 * the shared services of the default scenes over a mod's games, under a look of one font.
 */
final class StandardClientScenario implements AutoCloseable {
    /**
     * Offers no maps and creates no games.
     */
    static final class MaplessGames implements ModGames {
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
    static final class FontLook implements ClientLook {
        private final @NotNull Font font;
        private final @NotNull List<@Nullable Faction> loadingPictures;

        FontLook(@NotNull Font font) {
            this.font            = font;
            this.loadingPictures = new ArrayList<>();
        }

        /**
         * @return the faction of each drawn loading picture in drawing order
         */
        @NotNull List<@Nullable Faction> getLoadingPictures() {
            return this.loadingPictures;
        }

        @Override
        public @NotNull Font getFont() {
            return this.font;
        }

        @Override
        public void drawLoadingPicture(@NotNull Canvas surface, @Nullable Faction faction) {
            this.loadingPictures.add(faction);
        }

        @Override
        public void close() {
            // The owner of the font closes it.
        }
    }

    private final @NotNull ModHost host;
    private final @NotNull BitmapFont font;
    private final @NotNull SceneClient client;
    private final @NotNull StandardClient standard;

    /**
     * Creates a {@link StandardClientScenario} instance over games without maps.
     *
     * @param storage the folder of the test install
     * @throws IOException  if the storage folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    StandardClientScenario(@NotNull Path storage) throws IOException, ModException {
        this(storage, new MaplessGames());
    }

    /**
     * Creates a {@link StandardClientScenario} instance over a mod's games.
     *
     * @param storage the folder of the test install
     * @param games   the mod's games
     * @throws IOException  if the storage folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    StandardClientScenario(@NotNull Path storage, @NotNull ModGames games) throws IOException, ModException {
        this(ClientLaunchScenario.openHost(storage, List.of()), games);
    }

    /**
     * Creates a {@link StandardClientScenario} instance of a mod over the mod's games.
     *
     * @param storage the folder of the test install
     * @param mod     the mod, for example one that registers the content the games use
     * @param games   the mod's games
     * @throws IOException  if the storage folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    StandardClientScenario(@NotNull Path storage, @NotNull Mod mod, @NotNull ModGames games) throws IOException, ModException {
        this(ClientLaunchScenario.openHost(storage, mod), games);
    }

    /**
     * Creates a {@link StandardClientScenario} instance of a booted mod over games without maps.
     *
     * @param host the host of the mod, closed with the scenario
     */
    StandardClientScenario(@NotNull ModHost host) {
        this(host, new MaplessGames());
    }

    private StandardClientScenario(@NotNull ModHost host, @NotNull ModGames games) {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        this.host     = host;
        this.font     = ClientLaunchScenario.createFont(canvas);
        this.client   = ClientLaunchScenario.createClient(this.host, canvas);
        this.standard = new StandardClient(this.client, games, new FontLook(this.font));
    }

    /**
     * @return the mod's host
     */
    @NotNull ModHost getHost() {
        return this.host;
    }

    /**
     * @return the offscreen client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the shared services of the default scenes
     */
    @NotNull StandardClient getStandard() {
        return this.standard;
    }

    /**
     * @return the run's settings, the engine settings among them
     */
    @NotNull SettingValues getSettings() {
        return this.host.getRun().getContext().getSettings();
    }


    /**
     * Starts the client on a scene and runs its first frame.
     *
     * @param scene the scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    void start(@NotNull ClientScene scene) throws IOException, ModException {
        this.client.start(started -> scene);
        this.client.runFrame(0, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
    }

    /**
     * Presses and releases a key.
     *
     * @param key the key
     */
    void press(@NotNull Key key) {
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, 0));
    }

    /**
     * Disposes resources: closes the shared services of the default scenes, the client, the font and the mod's host.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.standard::close,
                this.client::close,
                this.font::close,
                this.host::close
        );
    }
}

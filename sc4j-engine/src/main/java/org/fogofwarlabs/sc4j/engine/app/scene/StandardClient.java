package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the shared services of the engine's default scenes on one client: the client, the mod's games, the look ({@link ClientLook}), the
 * engine texts of the run's locale and the main menu the scenes return to. It records a game's replay in the run's first replay format
 * ({@link GameFileFormat#createRecording}) and stores it in the mod's replay folder. The main menu owns it and closes it when the client ends.
 */
public final class StandardClient implements AutoCloseable {
    /**
     * The ticks between two state hash checkpoints of a recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 100;

    private static final @NotNull Logger LOGGER = Logger.of(StandardClient.class);

    private static final @NotNull String REPLAY_PREFIX = "game-";

    private final @NotNull SceneClient client;
    private final @NotNull ModGames games;
    private final @NotNull ClientLook look;

    private final @NotNull AppTexts texts;

    private @Nullable StandardMenuScene menu;

    /**
     * Creates a {@link StandardClient} instance; it owns the look and closes it with itself.
     *
     * @param client the client the scenes run on
     * @param games  the mod's games
     * @param look   the look of the scenes
     */
    public StandardClient(@NotNull SceneClient client, @NotNull ModGames games, @NotNull ClientLook look) {
        this.client = client;
        this.games  = games;
        this.look   = look;

        this.texts = new AppTexts(client.getRun().getContext().getLocale());

        this.menu = null;
    }

    /**
     * @return the client the scenes run on
     */
    public @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the mod's games
     */
    public @NotNull ModGames getGames() {
        return this.games;
    }

    /**
     * @return the look of the scenes
     */
    public @NotNull ClientLook getLook() {
        return this.look;
    }

    /**
     * @return the engine texts of the run's locale
     */
    public @NotNull AppTexts getTexts() {
        return this.texts;
    }

    /**
     * Sets the main menu the scenes return to; the client keeps it open as its retained scene.
     *
     * @param menu the main menu
     */
    public void setMenu(@NotNull StandardMenuScene menu) {
        this.menu = menu;

        this.client.getScenes().setRetainedScene(menu);
    }


    /**
     * Shows the main menu again, for a scene that is left; without a menu the client ends.
     */
    public void showMenu() {
        StandardMenuScene current = this.menu;

        if (current == null) {
            this.client.requestQuit();

            return;
        }

        this.client.getScenes().replace(current);
    }

    /**
     * Opens a popup over the current scene: pushes its layer on the client's layer stack and plays the open sound.
     *
     * @param popup the popup's layer, modal and centered
     */
    public void openPopup(@NotNull UiLayer popup) {
        this.client.getLayers().push(popup);
        this.look.play(ClientSound.OPEN);
    }

    /**
     * Closes a popup: takes its layer off the client's layer stack.
     *
     * @param popup the popup's layer
     */
    public void closePopup(@NotNull UiLayer popup) {
        this.client.getLayers().remove(popup);
    }

    /**
     * Creates the recording of a game's replay in the run's first replay format.
     *
     * @param start the start of the game, before its first tick
     * @return the created {@link GameRecording} instance, or {@code null} if the run has no replay format or its first one records no games
     */
    public @Nullable GameRecording createRecording(@NotNull RecordingStart start) {
        GameFileFormat<?> format = this.client.getRun().findRecordingFormat();

        return format != null ? format.createRecording(start, CHECKPOINT_INTERVAL) : null;
    }

    /**
     * Stores a recorded replay in the mod's replay folder, named with the file name extension of the run's first replay format
     * ({@link ModRun#writeReplay}).
     *
     * @param recording the recording of the replay, created by {@link #createRecording}
     * @param seed      the game's seed, which names the file
     * @return the replay's file name, or an empty text if it cannot be stored
     */
    public @NotNull String storeReplay(@NotNull GameRecording recording, long seed) {
        String baseName = REPLAY_PREFIX + seed;

        try {
            return this.client.getRun().writeReplay(recording, baseName);
        } catch (IOException exception) {
            LOGGER.warning("REPLAY NOT STORED: {0} ({1})", baseName, exception.getMessage());

            return "";
        }
    }

    /**
     * Disposes resources: closes the look.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.look::close
        );
    }
}

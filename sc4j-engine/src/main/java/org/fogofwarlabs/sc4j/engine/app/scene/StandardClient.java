package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkAccount;
import org.fogofwarlabs.sc4j.engine.app.*;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the shared services of the engine's default scenes on one client: the client, the mod's games, the look ({@link ClientLook}), the
 * engine texts in the run's current locale and the main menu the scenes return to. It names players by their faction ({@link #getPlayerName}),
 * describes a game's setup ({@link #describe}), records a game's replay in the run's first replay format ({@link GameFileFormat#createRecording})
 * and stores it in the mod's replay library ({@link #getReplays()}), saves a game in the run's first save format to the mod's save folder
 * ({@link #storeSave}), creates the client's network rooms ({@link #createRoomSessionFactory}) and binds the button sounds of the menus and popups
 * ({@link #bindSounds}). The main menu owns it and closes it when the client ends.
 */
public class StandardClient implements AutoCloseable {
    /**
     * The ticks between two state hash checkpoints of a recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 100;

    private static final @NotNull Logger LOGGER = Logger.of(StandardClient.class);

    private static final @NotNull String SAVE_PREFIX = "save-";
    private static final @NotNull String TICK_SEPARATOR = "-";

    private final @NotNull SceneClient client;
    private final @NotNull ModGames games;
    private final @NotNull ClientLook look;

    private final @NotNull AppTexts texts;
    private final @NotNull ReplayLibrary replays;

    private @Nullable ClientScene menu;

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

        this.texts   = new AppTexts(client.getRun().getContext());
        this.replays = new ReplayLibrary(client.getRun());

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
     * @return the engine texts, which follow the run's current locale ({@link ModContext#getLocale()})
     */
    public @NotNull AppTexts getTexts() {
        return this.texts;
    }

    /**
     * @return the replays of the mod's replay folder, which the scenes store their games' replays in
     */
    public @NotNull ReplayLibrary getReplays() {
        return this.replays;
    }

    /**
     * Sets the main menu the scenes return to, the {@link StandardMenuScene} or a mod's own menu scene; the client keeps it open as its
     * retained scene.
     *
     * @param menu the main menu
     */
    public void setMenu(@NotNull ClientScene menu) {
        this.menu = menu;

        this.client.getScenes().setRetainedScene(menu);
    }


    /**
     * Returns the shown name of a player slot: the look's name of its faction ({@link ClientLook#getNames()}), or {@code Player} and the slot
     * index plus one for a slot without faction.
     *
     * @param slot the player slot
     * @return the shown name
     */
    public @NotNull String getPlayerName(@NotNull PlayerSlot slot) {
        Faction faction = slot.getFaction();

        return faction != null ? this.look.getNames().getName(faction) : this.texts.format(AppText.PLAYER, slot.getSlotIndex() + 1);
    }

    /**
     * Returns the local player's name in network rooms: the name of the run's Beacon.Link account with its tag ({@link LinkAccount#getTaggedName()}),
     * or {@value BeaconLink#GUEST_NAME} for a run without an account.
     *
     * @return the name
     */
    public @NotNull String getMemberName() {
        BeaconLink beaconLink = this.client.getRun().getServices().findBeaconLink();
        LinkAccount account = beaconLink == null ? null : beaconLink.getAccount();

        return account == null ? BeaconLink.GUEST_NAME : account.getTaggedName();
    }

    /**
     * Shows the main menu again, for a scene that is left; without a menu the client ends.
     */
    public void showMenu() {
        ClientScene current = this.menu;

        if (current == null) {
            this.client.requestQuit();

            return;
        }

        this.client.getScenes().replace(current);
    }

    /**
     * Describes a game: the map's name and the players of its human and computer slots ({@link AppText#SETUP_DESCRIPTION}), each by its shown
     * name ({@link #getPlayerName}).
     *
     * @param setup the game's setup
     * @return the description, the map's name alone for a setup without human and computer slots
     */
    public @NotNull String describe(@NotNull GameSetup setup) {
        List<String> players = new ArrayList<>();

        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(setup.getPlayers())) {
            players.add(this.getPlayerName(slot));
        }

        if (players.isEmpty()) {
            return setup.getMap().getName();
        }

        return this.texts.format(AppText.SETUP_DESCRIPTION, setup.getMap().getName(), String.join(this.texts.get(AppText.SETUP_AGAINST), players));
    }

    /**
     * Binds the button sounds of a menu's or a popup's layer in its controller ({@link LayerController#bindAll()}): a button that runs plays
     * {@link ClientSound#CLICK} before the handlers bound after, and an enabled, unselected button the pointer moves onto plays
     * {@link ClientSound#HOVER}. Each call binds the sounds once more.
     *
     * @param layer the layer
     */
    public void bindSounds(@NotNull UiLayer layer) {
        layer.getController().bindAll().onActivated(this::playClick).onHovered(this::playHover);
    }

    private void playClick(@NotNull Widget widget) {
        if (widget instanceof Button) {
            this.look.play(ClientSound.CLICK);
        }
    }

    private void playHover(@NotNull Widget widget) {
        if (widget instanceof Button button && button.isEnabled() && !button.isSelected()) {
            this.look.play(ClientSound.HOVER);
        }
    }

    /**
     * Opens a new popup over the current scene: binds its button sounds ({@link #bindSounds}), pushes its layer on the client's layer stack and
     * plays the open sound.
     *
     * @param popup the popup's layer, modal and centered, not opened before
     */
    public void openPopup(@NotNull UiLayer popup) {
        this.bindSounds(popup);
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
     * Creates the factory of the client's network rooms: rooms of the mod's games under the run's mod identity on the client's work scope and the
     * system clock, whose started games are recorded in the run's first replay format.
     *
     * @param settings the settings of the games' links, transport timing and snapshot interval
     * @return the created {@link RoomSessionFactory} instance
     */
    public @NotNull RoomSessionFactory createRoomSessionFactory(@NotNull NetworkGameSettings settings) {
        ModRun run = this.client.getRun();

        return new RoomSessionFactory(this.client.getWork(), NetworkClock.SYSTEM, run.getIdentity(), this.games, settings, run.findRecordingFormat());
    }

    /**
     * Stores a recorded replay in the mod's replay library ({@link ReplayLibrary#store}), named by its recording time.
     *
     * @param recording the recording of the replay, created by {@link #createRecording}
     * @return the replay's file name, or an empty text if it cannot be stored
     */
    public @NotNull String storeReplay(@NotNull GameRecording recording) {
        try {
            return this.replays.store(recording);
        } catch (IOException | IllegalStateException exception) {
            LOGGER.warning("REPLAY NOT STORED: {0}", exception.getMessage());

            return "";
        }
    }

    /**
     * Saves a game between two ticks in the mod's save folder, in the run's first save format ({@link ModRun#writeSave}), named by the game's
     * seed and tick.
     *
     * @param game the game
     * @return the saved game's file name, or an empty text if it cannot be saved
     */
    public @NotNull String storeSave(@NotNull Game game) {
        String baseName = SAVE_PREFIX + game.getSetup().getSeed() + TICK_SEPARATOR + game.getClock().getTick();

        try {
            return this.client.getRun().writeSave(game, baseName);
        } catch (IOException | IllegalStateException | IllegalArgumentException exception) {
            LOGGER.warning("GAME NOT SAVED: {0} ({1})", baseName, exception.getMessage());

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

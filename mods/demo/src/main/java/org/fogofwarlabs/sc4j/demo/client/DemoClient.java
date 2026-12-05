package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkAccount;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.TextColorHook;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogBuilder;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormatRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Holds the shared services of the demo's scenes on one client: the client, the demo's content, maps and games, the pack font, the visual sprites, the
 * notification sounds, the demo's look made of the pack's pictures ({@link DemoSkin}: screens, emblems, the menu theme, the HUD themes and the
 * cursors), the dialogs of the pack, the shown names of the content, the music of the menus and the games ({@link #playMusic}) and the options
 * ({@link DemoOptions}, over the run's settings and options). The main menu owns it and closes it when the client ends.
 */
public final class DemoClient implements AutoCloseable {
    /**
     * The id of the pack font of the demo's texts; the pack also has its detail face at twice the size ({@code body-2x}) for scaled displays.
     */
    public static final @NotNull String FONT = "body";

    /**
     * The music of the menus: the pack ids of its pieces.
     */
    public static final @NotNull List<@NotNull ResourceKey> MENU_MUSIC = List.of(ResourceKey.of("music-hearth"));
    /**
     * The music of a game and a replay, the pieces in turn.
     */
    public static final @NotNull List<@NotNull ResourceKey> GAME_MUSIC = List.of(ResourceKey.of("music-ford"), ResourceKey.of("music-ridge"));

    /**
     * The team colours by colour index, packed {@code 0xRRGGBB}: the first player's blue, the second player's red and the neutral grey.
     */
    private static final @NotNull List<@NotNull Integer> TEAM_COLORS = List.of(0x3C78D8, 0xD8503C, 0xC8C8C8);

    private static final char WORD_SEPARATOR = '-';
    private static final @NotNull String SLOT_PREFIX = "Player ";

    /**
     * The folder of the dialog files among the pack's files: dialog {@code id} is the file {@code dialogs/id}.
     */
    private static final @NotNull String DIALOG_FOLDER = "dialogs/";

    /**
     * Opens the shared services of the demo's scenes.
     *
     * @param client  the client
     * @param content the demo content
     * @param maps    the demo maps
     * @return the created {@link DemoClient} instance, closed by the caller
     * @throws IOException if the font, a sprite sheet, a sound or a picture of the pack cannot be read
     */
    public static @NotNull DemoClient open(@NotNull SceneClient client, @NotNull DemoContent content, @NotNull DemoMaps maps) throws IOException {
        DemoGames games = new DemoGames(client.getRun().getGameDefinition(), content, maps);
        DemoSprites sprites = DemoSprites.load(content, client.getRun().getGameDefinition().getContentDefinition());
        BitmapFont font = BitmapFont.load(client.getCanvas(), content.getPack(), ResourceKey.of(FONT), TextColorHook.NONE);
        DemoSounds sounds;

        try {
            sounds = DemoSounds.open(content, client.getAudio());
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    font::close
            );

            throw exception;
        }

        DemoOptions options = new DemoOptions(client.getRun());

        try {
            return new DemoClient(client, content, maps, games, font, sprites, sounds, DemoSkin.open(client, content, font), options);
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    sounds::close,
                    font::close
            );

            throw exception;
        }
    }

    /**
     * Creates the read-only view of a game: the engine default view with the demo's team colours. The client's games and replays show their
     * game through it.
     *
     * @param content     the demo content
     * @param game        the game, played on one of the demo's maps
     * @param localPlayer the player of the person at this machine, or {@code null} for a replay or an observer
     * @return the created {@link GameView} instance
     */
    public static @NotNull GameView createView(@NotNull DemoContent content, @NotNull Game game, @Nullable Player localPlayer) {
        return new StandardGameView.Builder(game).setLocalPlayer(localPlayer)
                                                 .setResourceKinds(content.getResourceKinds())
                                                 .setTeamColors(TEAM_COLORS)
                                                 .build();
    }

    /**
     * Names a playing slot by its faction, for the replay list; a slot without faction is named by its number.
     *
     * @param slot the slot
     * @return the shown name, for example {@code "Dawnhold"}
     */
    public static @NotNull String getSlotName(@NotNull PlayerSlot slot) {
        Faction faction = slot.getFaction();

        return faction != null ? getName(faction) : SLOT_PREFIX + (slot.getSlotIndex() + 1);
    }

    /**
     * Turns a content id into its shown name: words split at hyphens, each capitalized, for example {@code "muster-yard"} into
     * {@code "Muster Yard"}.
     *
     * @param type the content type
     * @return the shown name
     */
    public static @NotNull String getName(@NotNull ContentType type) {
        StringBuilder name = new StringBuilder();

        for (String word : type.getId().getName().split(String.valueOf(WORD_SEPARATOR))) {
            if (word.isEmpty()) {
                continue;
            }

            if (!name.isEmpty()) {
                name.append(' ');
            }

            name.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }

        return name.toString();
    }

    private final @NotNull SceneClient client;

    private final @NotNull DemoContent content;
    private final @NotNull DemoMaps maps;
    private final @NotNull DemoGames games;

    private final @NotNull BitmapFont font;
    private final @NotNull DemoSprites sprites;
    private final @NotNull DemoSounds sounds;
    private final @NotNull DemoSkin skin;

    private final @NotNull DemoOptions options;

    private final @NotNull ControlKindRegistry controlKinds;
    private final @NotNull DialogFormatRegistry dialogFormats;
    private final @NotNull DialogBuilder dialogBuilder;

    private DemoClient(@NotNull SceneClient client, @NotNull DemoContent content, @NotNull DemoMaps maps, @NotNull DemoGames games,
                       @NotNull BitmapFont font, @NotNull DemoSprites sprites, @NotNull DemoSounds sounds, @NotNull DemoSkin skin,
                       @NotNull DemoOptions options) {
        this.client = client;

        this.content = content;
        this.maps    = maps;
        this.games   = games;

        this.font    = font;
        this.sprites = sprites;
        this.sounds  = sounds;
        this.skin    = skin;

        this.options = options;

        this.controlKinds  = ControlKindRegistry.createStandard();
        this.dialogFormats = DialogFormatRegistry.createStandard();
        this.dialogBuilder = new DialogBuilder();
    }

    /**
     * @return the client the scenes run on
     */
    public @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the demo content
     */
    public @NotNull DemoContent getContent() {
        return this.content;
    }

    /**
     * @return the demo maps
     */
    public @NotNull DemoMaps getMaps() {
        return this.maps;
    }

    /**
     * @return the demo's games of the launch's game definition
     */
    public @NotNull DemoGames getGames() {
        return this.games;
    }

    /**
     * @return the pack font of the demo's texts
     */
    public @NotNull BitmapFont getFont() {
        return this.font;
    }

    /**
     * @return the theme of the demo's menus and popups, the skin's menu theme
     */
    public @NotNull Theme getTheme() {
        return this.skin.getTheme();
    }

    /**
     * @return the visual sprites and impacts
     */
    public @NotNull DemoSprites getSprites() {
        return this.sprites;
    }

    /**
     * @return the notification sounds
     */
    public @NotNull DemoSounds getSounds() {
        return this.sounds;
    }

    /**
     * @return the demo's look made of the pack's pictures
     */
    public @NotNull DemoSkin getSkin() {
        return this.skin;
    }

    /**
     * @return the options, which the options screen changes
     */
    public @NotNull DemoOptions getOptions() {
        return this.options;
    }

    /**
     * @return the player's locale, the language of the texts the demo shows where it has them
     */
    public @NotNull Locale getLocale() {
        return this.client.getRun().getContext().getLocale();
    }

    /**
     * @return the run's account, or {@code null} for a run without an account (a guest)
     */
    public @Nullable LinkAccount getAccount() {
        BeaconLink beaconLink = this.client.getRun().getServices().findBeaconLink();

        return beaconLink == null ? null : beaconLink.getAccount();
    }

    /**
     * @return the player's name in games, lobbies and Beacon.Link: the account's name, fixed when the account was made, or {@value BeaconLink#GUEST_NAME} for a guest
     */
    public @NotNull String getPlayerName() {
        LinkAccount account = this.getAccount();

        return account == null ? BeaconLink.GUEST_NAME : account.getName();
    }

    /**
     * @return the name the menus show: the account's name with its tag ({@code Name#abcd12}), or {@value BeaconLink#GUEST_NAME} for a guest
     */
    public @NotNull String getTaggedPlayerName() {
        LinkAccount account = this.getAccount();

        return account == null ? BeaconLink.GUEST_NAME : account.getTaggedName();
    }

    /**
     * @return the format the demo records its replays in: the first replay format of the run ({@link ModRun#findRecordingFormat()})
     * @throws IllegalStateException if the run has no replay format
     */
    public @NotNull GameFileFormat<?> getReplayFormat() {
        GameFileFormat<?> format = this.client.getRun().findRecordingFormat();

        if (format == null) {
            throw Exceptions.newIllegalStateException("The demo run has no replay format.");
        }

        return format;
    }


    /**
     * Plays music of the pack on the client's music, unless it plays already: the menus' {@link #MENU_MUSIC} or the games'
     * {@link #GAME_MUSIC}.
     *
     * @param pieces the pack ids of the pieces, played in turn
     */
    public void playMusic(@NotNull List<@NotNull ResourceKey> pieces) {
        this.client.getMusic().play(this.content.getPack(), pieces);
    }

    /**
     * Builds the layer of a dialog of the pack in the menus' theme, as {@link #fillDialog} fills it.
     *
     * @param id the dialog's id, its file {@code dialogs/id} among the pack's files
     * @return the layer
     * @throws IOException if the dialog cannot be read
     */
    public @NotNull UiLayer createDialog(@NotNull String id) throws IOException {
        UiLayer layer = new UiLayer(id, this.getTheme(), false);

        this.fillDialog(layer, id);

        return layer;
    }

    /**
     * Builds the widgets of a dialog of the pack into an empty layer, read in the format its file name chooses with the engine's control kinds,
     * and binds the button sounds first in the layer's controller: an activated button plays the click sound before the owner's handlers run,
     * and an enabled button the pointer moves onto plays the hover sound. The owner binds its handlers afterwards.
     *
     * @param layer the empty layer
     * @param id    the dialog's id, its file {@code dialogs/id} among the pack's files
     * @throws IOException if the dialog cannot be read
     */
    public void fillDialog(@NotNull UiLayer layer, @NotNull String id) throws IOException {
        RawFile file = this.content.getPack().load(ResourceTypes.FILE, ResourceKey.of(DIALOG_FOLDER + id));
        DialogDefinition definition = this.dialogFormats.read(file, id, this.controlKinds);

        this.dialogBuilder.fill(layer, definition);
        layer.getController().bindAll().onActivated(this::playClick).onHovered(this::playHover);
    }

    private void playClick(@NotNull Widget widget) {
        if (widget instanceof Button) {
            this.sounds.play(DemoSounds.CLICK);
        }
    }

    private void playHover(@NotNull Widget widget) {
        if (widget instanceof Button button && button.isEnabled() && !button.isSelected()) {
            this.sounds.play(DemoSounds.HOVER);
        }
    }

    /**
     * Describes a game's setup for a list or a title: the map and the factions of the players.
     *
     * @param setup the setup
     * @return the description, for example {@code "Ashen Ford: Dawnhold against Cindermaw"}
     */
    public @NotNull String describe(@NotNull GameSetup setup) {
        StringBuilder text = new StringBuilder(setup.getMap().getName()).append(':');
        String separator = " ";

        for (PlayerSlot slot : setup.getPlayers()) {
            Faction faction = slot.getFaction();

            if (faction != null) {
                text.append(separator).append(getName(faction));
                separator = " against ";
            }
        }

        return text.toString();
    }

    /**
     * Disposes resources: releases the pictures of the skin, the sounds and the font texture.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.skin::close,
                this.sounds::close,
                this.font::close
        );
    }
}

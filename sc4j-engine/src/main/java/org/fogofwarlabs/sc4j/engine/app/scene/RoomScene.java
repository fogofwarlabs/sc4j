package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows a network room of the engine default client before its game starts, built in code over the room's {@link RoomSession}: the room's map,
 * a table of its members (name, slot, faction and whether they are ready or still receive the map), the faction of the local member's slot
 * among the content's factions ({@link Faction#KIND}), the room's chat with an input and Send, and a status line. The status line shows what
 * the local member waits for, why the last faction or ready request, chat line or start failed until the next one succeeds, and why a refused
 * or closed room ended. Ready toggles the local member's ready flag and reads Not ready while the flag is set; Start, shown to the host only,
 * starts the game once every member is ready, with the client time as its seed; Leave closes the room and shows the scene the room came from.
 * <p>
 * When the game starts, on the host after Start and on every other machine once the start reached it, the scene turns its controls off, shows
 * that the game started and hands the room over to the {@link NetworkGameScene} that plays its game, through the {@link StandardLoadingScene}
 * that prepares it; the scene of the game owns the room from then on.
 */
public final class RoomScene implements ClientScene {
    /**
     * The id of the send button, the dialog's default button.
     */
    public static final int SEND_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the ready button.
     */
    public static final int READY_ID = SEND_ID + 1;
    /**
     * The id of the start button.
     */
    public static final int START_ID = SEND_ID + 2;
    /**
     * The id of the leave button.
     */
    public static final int LEAVE_ID = SEND_ID + 3;
    /**
     * The id of the member table.
     */
    public static final int MEMBERS_ID = 2;
    /**
     * The id of the status line.
     */
    public static final int STATUS_ID = 3;
    /**
     * The id of the map value.
     */
    public static final int MAP_ID = 4;
    /**
     * The id of the chat log.
     */
    public static final int CHAT_ID = 5;
    /**
     * The id of the chat input.
     */
    public static final int CHAT_INPUT_ID = 6;

    private static final @NotNull String NONE = "-";

    private static final int DIALOG_WIDTH = 520;
    private static final int DIALOG_MARGIN = 16;
    private static final int MEMBER_ROWS = 3;
    private static final float @NotNull [] MEMBER_COLUMNS = {0.34f, 0.12f, 0.26f, 0.28f};
    private static final int CHAT_ROWS = 3;

    private static final int READY_COLOR = 0xFFFFFFFF;
    private static final int WAITING_COLOR = 0x909090FF;
    private static final int CHAT_COLOR = 0xE0E0E0FF;

    private final @NotNull StandardClient standard;
    private final @NotNull RoomSession<?> session;
    private final @NotNull ClientScene back;
    private final @NotNull List<@NotNull Faction> factions;

    private final @NotNull Label map;
    private final @NotNull TableBox members;
    private final @NotNull ComboBox factionList;
    private final @NotNull ChatLogBox chat;
    private final @NotNull TextInput chatInput;
    private final @NotNull Label status;
    private final @NotNull Button ready;
    private final @NotNull UiLayer layer;

    private @NotNull List<@NotNull RoomChatLine> shownChat;
    private @Nullable StandardLoadingScene loadingScene;
    private @Nullable String actionFailure;

    /**
     * Creates a {@link RoomScene} instance; the scene owns the room and closes it when it closes, unless it handed the room over to the scene of
     * its game.
     *
     * @param standard the shared services of the default scenes
     * @param session  the room, hosted or joined
     * @param back     the scene Leave shows, such as the room list the room came from
     */
    public RoomScene(@NotNull StandardClient standard, @NotNull RoomSession<?> session, @NotNull ClientScene back) {
        AppTexts texts = standard.getTexts();
        MenuLayerBuilder builder = new MenuLayerBuilder("room", standard.getLook().getTheme(), false, texts.get(AppText.ROOM_TITLE), DIALOG_WIDTH);
        List<String> memberHeaders = List.of(texts.get(AppText.ROOM_PLAYER), texts.get(AppText.ROOM_SLOT), texts.get(AppText.SETUP_FACTION),
                                             texts.get(AppText.ROOM_STATUS));

        this.standard = standard;
        this.session  = session;
        this.back     = back;
        this.factions = standard.getClient().getRun().getGameDefinition().getContentDefinition().getTypes(Faction.KIND).getTypes();

        this.map         = builder.addValue(texts.get(AppText.SETUP_MAP), NONE);
        this.members     = builder.addTable(MEMBER_ROWS, MEMBER_COLUMNS, memberHeaders, false);
        this.factionList = builder.addList(texts.get(AppText.SETUP_FACTION));
        this.chat        = builder.addWidget(new ChatLogBox(GameLobby.MAXIMUM_CHAT_LINES), CHAT_ROWS);
        this.chatInput   = builder.addInput(texts.get(AppText.ROOM_CHAT), RoomChatLine.MAXIMUM_TEXT_LENGTH);

        builder.addButton(texts.get(AppText.ROOM_SEND));

        this.status = builder.addText("");
        this.ready  = builder.addButton(texts.get(AppText.ROOM_READY));

        builder.addButton(texts.get(AppText.SETUP_START));
        builder.addButton(texts.get(AppText.ROOM_LEAVE));

        this.layer = builder.build();

        this.shownChat     = List.of();
        this.loadingScene  = null;
        this.actionFailure = null;

        this.map.setId(MAP_ID);
        this.members.setId(MEMBERS_ID);
        this.chat.setId(CHAT_ID);
        this.chatInput.setId(CHAT_INPUT_ID);
        this.status.setId(STATUS_ID);
        this.layer.setMargin(DIALOG_MARGIN);
        this.fillFactions();

        LayerController controller = this.layer.getController();

        controller.bind(this.factionList).onChanged(list -> this.requestFaction());
        controller.bind(SEND_ID).onActivated(button -> this.sendChat());
        controller.bind(READY_ID).onActivated(button -> this.toggleReady());
        controller.bind(START_ID).onActivated(button -> this.start());
        controller.bind(LEAVE_ID).onActivated(button -> this.standard.getClient().getScenes().replace(this.back));
    }

    /**
     * @return the dialog of the scene
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }

    /**
     * @return the room the scene shows
     */
    public @NotNull RoomSession<?> getSession() {
        return this.session;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Shows the room as this machine knows it.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        this.showRoom();
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Polls the room and shows it, hands it over to the scene of its started game or shows why the room ended.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        try {
            this.session.poll();
        } catch (IOException exception) {
            this.showEnded(this.standard.getTexts().format(AppText.ROOM_FAILED, LanScene.describe(exception)));

            return;
        }

        if (this.session.getNetworkGame().isStarted()) {
            this.onGameStarted();

            return;
        }

        GameLobby<?> lobby = this.session.getLobby();
        LobbyState state = lobby.getLobbyState();

        if (state == LobbyState.REFUSED || state == LobbyState.CLOSED) {
            LobbyFailure failure = lobby.findFailure();
            AppTexts texts = this.standard.getTexts();

            this.showEnded(failure != null ? failure.describe(texts.getLocale()) : texts.get(AppText.ROOM_CLOSED));

            return;
        }

        this.showRoom();
    }

    /**
     * Called once when the room's game started, on the host after Start and on every other machine once the start reached it: turns the controls
     * off, shows that the game started and switches to the {@link StandardLoadingScene} of the {@link NetworkGameScene} of the room, which owns
     * the room from then on. The loading picture is of the faction of this machine's player.
     */
    private void onGameStarted() {
        if (this.loadingScene != null) {
            return;
        }

        NetworkGameScene started = new NetworkGameScene(this.standard, this.session);
        GameSetup setup = started.getGame().getSetup();
        Player person = this.session.getNetworkGame().findLocalPlayer();
        Faction faction = person != null ? NetworkGameScene.findSlot(setup, person).findFaction() : null;
        StandardLoadingScene loading = new StandardLoadingScene(this.standard, setup.getMap().getName(), setup.getPlayers(), faction, started);

        this.loadingScene = loading;

        this.showRoom();
        this.setControlsEnabled(false);
        this.status.setText(this.standard.getTexts().get(AppText.ROOM_STARTED));
        this.standard.getClient().getScenes().replace(loading);
    }

    private void fillFactions() {
        ContentNames names = this.standard.getLook().getNames();
        List<String> entries = new ArrayList<>(this.factions.size());

        for (Faction faction : this.factions) {
            entries.add(names.getName(faction));
        }

        this.factionList.setEntries(entries);
        this.factionList.setSelection(ComboBox.NO_SELECTION);
        this.factionList.setEnabled(!entries.isEmpty());
    }

    /**
     * Shows the room as this machine knows it: its map, its members, its chat, the label of Ready and what the local member waits for, or the
     * last failed action.
     */
    private void showRoom() {
        AppTexts texts = this.standard.getTexts();
        GameLobby<?> lobby = this.session.getLobby();
        RoomState room = lobby.findRoom();
        List<RoomChatLine> lines = lobby.getChat();

        this.map.setText(room == null ? NONE : room.getMap().getName());
        this.showMembers(room);

        if (!lines.equals(this.shownChat)) {
            this.chat.clear();

            for (RoomChatLine line : lines) {
                this.chat.addLine(texts.format(AppText.ROOM_CHAT_LINE, line.getName(), line.getText()), CHAT_COLOR);
            }

            this.shownChat = lines;
        }

        if (this.loadingScene != null) {
            return;
        }

        Widget start = this.layer.getController().get(START_ID, Widget.class);
        RoomMember local = lobby.findLocalMember();
        boolean open = lobby.getLobbyState() == LobbyState.OPEN;
        String failure = this.actionFailure;

        this.ready.setEnabled(open && local != null);
        this.ready.setText(texts.get(local != null && local.isReady() ? AppText.ROOM_NOT_READY : AppText.ROOM_READY));
        start.setVisible(lobby.isHost());
        start.setEnabled(this.session.isReadyToStart());
        this.status.setText(failure != null ? failure : this.describeWaiting(lobby));
    }

    private void showMembers(@Nullable RoomState room) {
        List<TableRow> rows = room == null ? List.of() : this.createMemberRows(room);

        if (!rows.equals(this.members.getRows())) {
            this.members.setRows(rows);
        }
    }

    /**
     * Creates a row of each member: name, slot number, faction and state, bright for a ready member.
     */
    private @NotNull List<@NotNull TableRow> createMemberRows(@NotNull RoomState room) {
        AppTexts texts = this.standard.getTexts();
        ContentNames names = this.standard.getLook().getNames();
        List<TableRow> rows = new ArrayList<>();

        for (RoomMember member : room.getMembers()) {
            RoomSlot slot = room.findSlot(member);
            Faction faction = slot == null ? null : slot.findFaction();
            String state = switch (member.getMapState()) {
                case PRESENT -> texts.get(member.isReady() ? AppText.ROOM_READY : AppText.ROOM_NOT_READY);
                case TRANSFERRING -> texts.format(AppText.ROOM_MAP_PROGRESS, member.getMapProgress());
                case MISSING -> texts.get(AppText.ROOM_NO_MAP);
                case UNKNOWN -> NONE;
            };
            List<String> cells = List.of(member.getName(), slot == null ? NONE : Integer.toString(slot.getIndex() + 1),
                                         faction == null ? NONE : names.getName(faction), state);

            rows.add(new TableRow(cells, member.isReady() ? READY_COLOR : WAITING_COLOR, null));
        }

        return rows;
    }

    private @NotNull String describeWaiting(@NotNull GameLobby<?> lobby) {
        AppTexts texts = this.standard.getTexts();

        if (lobby.getLobbyState() != LobbyState.OPEN) {
            return texts.get(AppText.ROOM_JOINING);
        }

        if (!lobby.isHost()) {
            return texts.get(AppText.ROOM_WAITING_HOST);
        }

        return texts.get(this.session.isReadyToStart() ? AppText.ROOM_EVERYONE_READY : AppText.ROOM_WAITING_PLAYERS);
    }

    /**
     * Shows the room's end: the room's last state, the reason in the status line and no control but Leave.
     */
    private void showEnded(@NotNull String reason) {
        this.showMembers(this.session.getLobby().findRoom());
        this.setControlsEnabled(false);
        this.status.setText(reason);
    }

    private void setControlsEnabled(boolean enabled) {
        LayerController controller = this.layer.getController();

        this.factionList.setEnabled(enabled && !this.factions.isEmpty());
        this.chatInput.setEnabled(enabled);
        controller.get(SEND_ID, Widget.class).setEnabled(enabled);
        this.ready.setEnabled(enabled);
        controller.get(START_ID, Widget.class).setEnabled(enabled);
    }

    /**
     * Asks the room for the chosen faction of the local member's slot; nothing for a member without a slot.
     */
    private void requestFaction() {
        GameLobby<?> lobby = this.session.getLobby();
        RoomState room = lobby.findRoom();
        RoomMember local = lobby.findLocalMember();
        RoomSlot slot = room == null || local == null ? null : room.findSlot(local);
        int selection = this.factionList.getSelection();

        if (slot == null || lobby.getLobbyState() != LobbyState.OPEN) {
            return;
        }

        this.request(RoomChange.faction(slot, selection >= 0 && selection < this.factions.size() ? this.factions.get(selection) : null));
    }

    private void toggleReady() {
        GameLobby<?> lobby = this.session.getLobby();
        RoomMember local = lobby.findLocalMember();

        if (local == null || lobby.getLobbyState() != LobbyState.OPEN) {
            return;
        }

        this.request(RoomChange.ready(!local.isReady()));
    }

    private void request(@NotNull RoomChange change) {
        try {
            this.session.getLobby().request(change);
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            this.showActionFailure(exception);

            return;
        }

        this.actionFailure = null;
    }

    private void sendChat() {
        String text = this.chatInput.getText().strip();

        if (text.isEmpty() || this.session.getLobby().getLobbyState() != LobbyState.OPEN) {
            return;
        }

        try {
            this.session.getLobby().sendChat(text);
        } catch (IOException | IllegalStateException exception) {
            this.showActionFailure(exception);

            return;
        }

        this.actionFailure = null;
        this.chatInput.setText("");
    }

    private void start() {
        if (!this.session.isReadyToStart()) {
            return;
        }

        try {
            this.session.start(this.standard.getClient().getTime());
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            this.showActionFailure(exception);

            return;
        }

        this.actionFailure = null;
        this.onGameStarted();
    }

    /**
     * Shows why an action failed in the status line, which keeps it until the next action succeeds.
     */
    private void showActionFailure(@NotNull Exception exception) {
        String failure = this.standard.getTexts().format(AppText.ROOM_FAILED, LanScene.describe(exception));

        this.actionFailure = failure;
        this.status.setText(failure);
    }

    /**
     * Returns the logical width the scene needs to show whole: the dialog's width with a margin on each side.
     *
     * @return the logical width the scene needs
     */
    @Override
    public int getMinimumWidth() {
        return this.layer.getMinimumWidth();
    }

    /**
     * Returns the logical height the scene needs to show whole: the dialog's height with a margin on each side.
     *
     * @return the logical height the scene needs
     */
    @Override
    public int getMinimumHeight() {
        return this.layer.getMinimumHeight();
    }

    /**
     * Draws the scene: the dialog, centered.
     *
     * @param surface the surface
     */
    @Override
    public void draw(@NotNull Canvas surface) {
        this.layer.place(surface.getWidth(), surface.getHeight());
        this.layer.draw(surface);
    }

    /**
     * Handles an input event the scene's stack hands to it: the dialog takes it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return this.layer.handleInput(event);
    }

    /**
     * Returns whether an edit control of the scene has the focus.
     *
     * @return {@code true} if the chat input has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Closes the room unless the scene handed it over to the scene of its game: a guest leaves it, a host's room ends for every guest. A loading
     * scene of the game whose switch is still requested ({@link SceneSwitcher#findPendingScene}) because the switcher closes is closed with the
     * scene of the game and the room.
     */
    @Override
    public void close() {
        StandardLoadingScene loading = this.loadingScene;

        if (loading == null) {
            this.session.close();

            return;
        }

        if (this.standard.getClient().getScenes().findPendingScene() == loading) {
            IgnoreException.execute(
                    loading::close
            );
        }
    }
}

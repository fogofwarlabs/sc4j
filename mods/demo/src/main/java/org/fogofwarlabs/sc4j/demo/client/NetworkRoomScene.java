package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.demo.net.DemoLobby;
import org.fogofwarlabs.sc4j.demo.net.DemoNetworkSettings;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows a room of a demo network game before the start: the room's map, its turn rate and a table of its members (player, slot, faction, and whether
 * they are ready or still wait for the map); the faction of this machine's slot, Ready (toggles this machine's ready flag), Start (the host, once
 * every member is ready) and Leave (back to the network screen). When the game starts, every machine opens its game scene over its room's
 * started network game ({@link DemoLobby#getNetworkGame()}); a refused or closed room goes back to the network screen with the reason
 * ({@link LobbyFailure#describe}).
 */
public final class NetworkRoomScene extends DemoMenuScene {
    /**
     * The pack id of the room screen's dialog.
     */
    public static final @NotNull String DIALOG = "network-room";

    /**
     * The id of the title, which names the room's map.
     */
    public static final int TITLE_ID = 2;
    /**
     * The id of the turn rate label.
     */
    public static final int TURN_RATE_ID = 5;
    /**
     * The id of the member table.
     */
    public static final int MEMBERS_ID = 10;
    /**
     * The id of the faction list.
     */
    public static final int FACTION_ID = 11;
    /**
     * The id of the status line.
     */
    public static final int STATUS_ID = 13;

    /**
     * The id of the ready button.
     */
    public static final int READY_ID = 20;
    /**
     * The id of the start button.
     */
    public static final int START_ID = 21;
    /**
     * The id of the leave button.
     */
    public static final int LEAVE_ID = 22;

    private static final @NotNull String TURN_RATE_PREFIX = "Turn rate ";

    /**
     * The member table's columns: player, slot, faction, status.
     */
    private static final float @NotNull [] MEMBER_COLUMNS = {0.34f, 0.18f, 0.22f, 0.26f};
    private static final @NotNull List<@NotNull String> MEMBER_HEADERS = List.of("Player", "Slot", "Faction", "Status");

    private static final @NotNull String SLOT_PREFIX = "Slot ";
    private static final @NotNull String OBSERVER = "Observer";
    private static final @NotNull String ANY_FACTION = "Any";

    private static final @NotNull String READY = "Ready";
    private static final @NotNull String NOT_READY = "Not ready";
    private static final @NotNull String RECEIVING_MAP = "Receiving map";
    private static final @NotNull String MISSING_MAP = "No map";
    private static final @NotNull String CHECKING_MAP = "Checking map";

    private static final int READY_COLOR = 0xE0E0E0FF;
    private static final int WAITING_COLOR = 0x909090FF;

    private final @NotNull MainMenuScene menu;
    private final @NotNull DemoNetworkSettings settings;
    private final @NotNull DemoLobby<?> lobby;

    private int shownFaction;
    private boolean started;

    /**
     * Creates a {@link NetworkRoomScene} instance; the scene closes the room unless its game starts.
     *
     * @param demo     the demo's shared services
     * @param menu     the main menu
     * @param settings where the network games run
     * @param lobby    this machine's room
     */
    public NetworkRoomScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu,
                            @NotNull DemoNetworkSettings settings, @NotNull DemoLobby<?> lobby) {
        super(demo, DIALOG);

        this.menu     = menu;
        this.settings = settings;
        this.lobby    = lobby;

        this.shownFaction = ComboBox.NO_SELECTION;
        this.started      = false;
    }

    /**
     * @return this machine's room
     */
    public @NotNull DemoLobby<?> getLobby() {
        return this.lobby;
    }

    /**
     * Called when the scene opened and its dialog is built: fills the dialog's controls and binds their handlers in its controller
     * ({@link #getController}). The default does nothing.
     * <p>
     * Makes the member table, lists the factions and shows the room as it is. Ready toggles this machine's ready flag, Start starts the game at
     * the host, Leave returns to the network screen.
     */
    @Override
    protected void onOpened() {
        LayerController controller = this.getController();
        ListBox members = controller.get(MEMBERS_ID, ListBox.class);
        List<String> factions = new ArrayList<>();

        this.requireLayer().replaceWidget(members, new TableBox(this.getDemo().getFont().getLineHeight(), MEMBER_COLUMNS, MEMBER_HEADERS, false));

        for (Faction faction : this.getDemo().getContent().getFactions()) {
            factions.add(DemoClient.getName(faction));
        }

        ComboBox factionBox = controller.get(FACTION_ID, ComboBox.class);

        factionBox.setEntries(factions);
        factionBox.setSelection(ComboBox.NO_SELECTION);

        controller.get(TURN_RATE_ID, Label.class).setText(TURN_RATE_PREFIX + this.lobby.getTurnRate());

        controller.bind(READY_ID).onActivated(button -> this.toggleReady());
        controller.bind(START_ID).onActivated(button -> this.start());
        controller.bind(LEAVE_ID).onActivated(button -> this.leave(""));

        this.showRoom();
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Polls the room, sends a changed faction choice, shows the room and opens the game once it started.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        GameLobby<?> room = this.lobby.getLobby();

        try {
            this.lobby.poll();

            int faction = this.getController().get(FACTION_ID, ComboBox.class).getSelection();
            RoomState current = room.getRoom();
            RoomMember local = room.getLocalMember();
            RoomSlot slot = current == null || local == null ? null : current.findSlot(local);

            if (faction != this.shownFaction && room.getLobbyState() == LobbyState.OPEN && slot != null) {
                this.shownFaction = faction;

                room.request(RoomChange.faction(slot, faction < 0 ? null : this.getDemo().getContent().getFactions().get(faction)));
            }
        } catch (IOException exception) {
            this.showStatus("The room failed: " + exception.getMessage());

            return;
        }

        LobbyFailure failure = room.getFailure();

        if (room.getStart() != null) {
            this.openGame(this.lobby);
        } else if (room.getLobbyState() == LobbyState.REFUSED || room.getLobbyState() == LobbyState.CLOSED) {
            this.leave(failure == null ? "" : failure.describe(this.getDemo().getLocale()));
        } else {
            this.showRoom();
        }
    }

    private void toggleReady() {
        GameLobby<?> room = this.lobby.getLobby();
        RoomMember local = room.getLocalMember();

        if (local == null || room.getLobbyState() != LobbyState.OPEN) {
            return;
        }

        try {
            room.request(RoomChange.ready(!local.isReady()));
        } catch (IOException | IllegalStateException | IllegalArgumentException exception) {
            this.showFailure(exception);
        }
    }

    private void start() {
        if (!this.lobby.isReadyToStart()) {
            return;
        }

        try {
            this.lobby.start(ControllerKind.HUMAN, this.getDemo().getClient().getTime());
            this.openGame(this.lobby);
        } catch (IOException | IllegalStateException | IllegalArgumentException exception) {
            this.showFailure(exception);
        }
    }

    /**
     * Returns to the network screen the room came from: the Beacon.Link tab for a room over Beacon.Link, with the reason a refused or closed
     * room ended.
     */
    private void leave(@NotNull String reason) {
        DemoClient demo = this.getDemo();

        demo.getClient().getScenes().replace(this.lobby.isOverBeaconLink() ? new BeaconLinkScene(demo, this.menu, this.settings, reason)
                                                                           : new NetworkScene(demo, this.menu, this.settings));
    }

    /**
     * Opens the game scene over the room's started game.
     */
    private void openGame(@NotNull DemoLobby<?> room) {
        if (this.started || !room.getNetworkGame().isStarted()) {
            return;
        }

        DemoClient demo = this.getDemo();

        this.started = true;

        demo.getClient().getScenes().replace(new DemoGameScene(demo, this.menu, room));
    }

    private void showRoom() {
        GameLobby<?> room = this.lobby.getLobby();
        RoomState current = room.getRoom();
        MapReference map = current == null ? null : current.getMap();
        List<TableRow> rows = new ArrayList<>();
        RoomMember local = room.getLocalMember();

        for (RoomMember member : current == null ? List.<RoomMember>of() : current.getMembers()) {
            RoomSlot slot = current.findSlot(member);
            Faction faction = slot == null ? null : slot.getFaction();
            String status = switch (member.getMapState()) {
                case PRESENT -> member.isReady() ? READY : NOT_READY;
                case TRANSFERRING -> RECEIVING_MAP + " " + member.getMapProgress() + "%";
                case MISSING -> MISSING_MAP;
                case UNKNOWN -> CHECKING_MAP;
            };

            rows.add(new TableRow(List.of(member.getName(), slot == null ? OBSERVER : SLOT_PREFIX + (slot.getIndex() + 1),
                                          faction == null ? ANY_FACTION : DemoClient.getName(faction), status),
                                  member.isReady() ? READY_COLOR : WAITING_COLOR, null));
        }

        LayerController controller = this.getController();
        TableBox members = controller.get(MEMBERS_ID, TableBox.class);
        Button start = controller.get(START_ID, Button.class);

        if (!rows.equals(members.getRows())) {
            members.setRows(rows);
        }

        controller.get(TITLE_ID, Label.class).setText(map == null ? "Joining the room" : "Room on " + map.getName());
        controller.get(READY_ID, Button.class).setText(local != null && local.isReady() ? "Not ready" : "Ready");
        start.setEnabled(this.lobby.isReadyToStart());
        start.setVisible(room.isHost());
        this.showStatus(room.isHost() ? this.lobby.isReadyToStart() ? "Everyone is ready: start the game." : "Waiting until everyone is ready."
                                      : "Waiting for the host to start.");
    }

    private void showStatus(@NotNull String status) {
        this.getController().get(STATUS_ID, Label.class).setText(status);
    }

    private void showFailure(@NotNull Exception exception) {
        this.showStatus(exception.getMessage() != null ? exception.getMessage() : exception.toString());
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link SceneSwitcher#setRetainedScene}) only when the switcher closes, also if it never opened it. It closes no other
     * scene it never opened, such as a requested scene it never switched to or a scene that failed to open.
     * <p>
     * The room closes unless its game started; the network game took the room.
     */
    @Override
    public void close() {
        if (!this.started) {
            this.lobby.close();
        }

        super.close();
    }
}

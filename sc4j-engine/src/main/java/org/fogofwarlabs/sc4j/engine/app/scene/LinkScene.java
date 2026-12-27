package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.chat.CommunityText;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.lobby.RoomFilter;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.RecentMaps;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.net.LatencyClass;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.fogofwarlabs.sc4j.net.discovery.RoomList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shows the engine default scene of the Beacon.Link rooms of the mod, built in code over a session of the run's Beacon.Link
 * ({@link LinkNetwork}, {@link LinkRoomDirectory}): the local player's name ({@link StandardClient#getMemberName()}), a node line, the room
 * filter ({@link RoomFilter}: search text, latency, largest player count, closed rooms), the rooms that pass it with their maps, members, turn
 * rates ({@link NetworkGameSettings#readTurnRate(RoomDescription)}), states and latencies, and a status line. The node line shows whether the
 * session reached its nodes, or why not. The room list follows the network once a node registered the session ({@link RoomList}, a search every
 * {@value #SEARCH_INTERVAL_MILLIS} ms), and Refresh searches again at once or opens a new session after the last one failed.
 * <p>
 * Join, or a double press on a room, joins the selected room and asks for the password of a private room ({@link StandardPrompt#openInput}); Host
 * opens a popup of the room name, the map (the recently hosted maps first, {@link RecentMaps}), the turn rate and public or private with a password,
 * and hosts that room. Both hand the session over to the room's {@link RoomScene}, which returns to this scene when it is left; the scene opens a new
 * session then. Back returns to the main menu. The status line shows why a join or a host failed, why the room list failed, and when a launch's room
 * was not found.
 */
public final class LinkScene implements ClientScene {
    /**
     * The id of the join button.
     */
    public static final int JOIN_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the host button, which opens the host popup.
     */
    public static final int HOST_ID = JOIN_ID + 1;
    /**
     * The id of the refresh button.
     */
    public static final int REFRESH_ID = JOIN_ID + 2;
    /**
     * The id of the back button.
     */
    public static final int BACK_ID = JOIN_ID + 3;
    /**
     * The id of the room table.
     */
    public static final int ROOMS_ID = 2;
    /**
     * The id of the status line.
     */
    public static final int STATUS_ID = 3;
    /**
     * The id of the node line.
     */
    public static final int NODES_ID = 4;
    /**
     * The id of the filter's search input.
     */
    public static final int SEARCH_ID = 5;
    /**
     * The id of the filter's latency list: any, good, fair or better.
     */
    public static final int LATENCY_ID = MenuLayerUtils.FIRST_LIST_ID;
    /**
     * The id of the filter's list of the largest player count: any, then {@link #PLAYER_COUNTS}.
     */
    public static final int PLAYERS_ID = LATENCY_ID + 1;
    /**
     * The id of the filter's list of the closed rooms: show or hide.
     */
    public static final int CLOSED_ROOMS_ID = LATENCY_ID + 2;

    /**
     * The id of the host popup's button that hosts the room, its default button.
     */
    public static final int CREATE_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the host popup's cancel button.
     */
    public static final int CANCEL_ID = CREATE_ID + 1;
    /**
     * The id of the host popup's room name input.
     */
    public static final int ROOM_NAME_ID = 2;
    /**
     * The id of the host popup's password input, enabled for a private room.
     */
    public static final int PASSWORD_ID = 3;
    /**
     * The id of the host popup's status line.
     */
    public static final int CREATE_STATUS_ID = 4;
    /**
     * The id of the host popup's map list.
     */
    public static final int MAP_ID = MenuLayerUtils.FIRST_LIST_ID;
    /**
     * The id of the host popup's turn rate list ({@link NetworkGameSettings#getTurnRates()}).
     */
    public static final int TURN_RATE_ID = MAP_ID + 1;
    /**
     * The id of the host popup's access list: public or private.
     */
    public static final int ACCESS_ID = MAP_ID + 2;

    /**
     * The largest player counts the filter offers after any.
     */
    public static final @NotNull List<@NotNull Integer> PLAYER_COUNTS = List.of(2, 4, 8);
    /**
     * The least time between the starts of two room searches, in milliseconds.
     */
    public static final long SEARCH_INTERVAL_MILLIS = 5_000L;
    /**
     * The file of the recently hosted maps in the mod's storage.
     */
    public static final @NotNull String RECENT_MAPS_FILE = "recent-maps.txt";

    private static final @NotNull Logger LOGGER = Logger.of(LinkScene.class);

    private static final @NotNull String NO_PASSWORD = "";
    private static final @NotNull String NOTE_SEPARATOR = " ";

    private static final int GOOD_CHOICE = 1;
    private static final int FAIR_CHOICE = 2;
    private static final int HIDE_CHOICE = 1;
    private static final int PRIVATE_CHOICE = 1;

    private static final int DIALOG_WIDTH = 600;
    private static final int DIALOG_MARGIN = 16;
    private static final int ROOM_ROWS = 5;
    private static final float @NotNull [] ROOM_COLUMNS = {0.3f, 0.24f, 0.12f, 0.14f, 0.2f};
    private static final int SEARCH_LENGTH = 32;
    private static final int ROOM_NAME_LENGTH = 32;
    private static final int PASSWORD_LENGTH = 32;

    private static final int OPEN_COLOR = 0xFFFFFFFF;
    private static final int CLOSED_COLOR = 0x909090FF;

    private static void fill(@NotNull ComboBox list, @NotNull List<@NotNull String> entries, int selection) {
        list.setEntries(entries);
        list.setSelection(selection);
    }


    private final @NotNull StandardClient standard;

    private final @NotNull NetworkGameSettings settings;
    private final @NotNull RoomSessionFactory rooms;
    private final @NotNull RoomFilter filter;

    private final @NotNull Label nodes;
    private final @NotNull TextInput searchInput;
    private final @NotNull ComboBox latencyList;
    private final @NotNull ComboBox playersList;
    private final @NotNull ComboBox closedList;
    private final @NotNull TableBox roomTable;
    private final @NotNull Label status;
    private final @NotNull UiLayer layer;

    private @Nullable LinkNetwork network;
    private @Nullable LinkRoomDirectory directory;
    private @Nullable RoomList<LinkParticipant> roomList;
    private @NotNull List<@NotNull FoundRoom<LinkParticipant>> shownRooms;
    private @Nullable JoinTarget pendingJoin;
    private @Nullable UiLayer popup;

    /**
     * Creates a {@link LinkScene} instance.
     *
     * @param standard the shared services of the default scenes
     */
    public LinkScene(@NotNull StandardClient standard) {
        this(standard, null);
    }

    /**
     * Creates a {@link LinkScene} instance that joins a room of a launch request if the first search that reaches a node finds it, and asks for
     * its password first if it is private; the status line shows when that search does not find it.
     *
     * @param standard   the shared services of the default scenes
     * @param launchRoom the Beacon.Link room to join ({@link JoinTarget#findBeaconLinkRoom()}), or {@code null} for none
     */
    public LinkScene(@NotNull StandardClient standard, @Nullable JoinTarget launchRoom) {
        AppTexts texts = standard.getTexts();
        Locale locale = texts.getLocale();
        MenuLayerBuilder builder = new MenuLayerBuilder("link", standard.getLook().getTheme(), false, texts.get(AppText.LINK_TITLE), DIALOG_WIDTH);
        List<String> roomHeaders = List.of(texts.get(AppText.LAN_ROOM), texts.get(AppText.FILES_MAP), texts.get(AppText.FILES_PLAYERS),
                                           texts.get(AppText.LINK_TURN_RATE), texts.get(AppText.ROOM_STATUS));

        this.standard = standard;

        this.settings = new NetworkGameSettings(standard.getClient().getRun().getGameDefinition().getTickRate());
        this.rooms    = standard.createRoomSessionFactory(this.settings);
        this.filter   = new RoomFilter();

        builder.addValue(texts.get(AppText.LAN_NAME), standard.getMemberName());

        this.nodes       = builder.addText("");
        this.searchInput = builder.addInput(texts.get(AppText.LINK_SEARCH), SEARCH_LENGTH);
        this.latencyList = builder.addList(CommunityText.LATENCY.get(locale));
        this.playersList = builder.addList(CommunityText.MAXIMUM_PLAYERS.get(locale));
        this.closedList  = builder.addList(CommunityText.CLOSED_GAMES.get(locale));
        this.roomTable   = builder.addTable(ROOM_ROWS, ROOM_COLUMNS, roomHeaders, true);
        this.status      = builder.addText("");

        builder.addButton(texts.get(AppText.LAN_JOIN));
        builder.addButton(texts.get(AppText.LAN_HOST));
        builder.addButton(texts.get(AppText.LAN_REFRESH));
        builder.addButton(texts.get(AppText.BACK));

        this.layer = builder.build();

        this.network     = null;
        this.directory   = null;
        this.roomList    = null;
        this.shownRooms  = List.of();
        this.pendingJoin = launchRoom;
        this.popup       = null;

        this.nodes.setId(NODES_ID);
        this.searchInput.setId(SEARCH_ID);
        this.roomTable.setId(ROOMS_ID);
        this.status.setId(STATUS_ID);
        this.layer.setMargin(DIALOG_MARGIN);
        this.fillFilter(locale);

        LayerController controller = this.layer.getController();

        controller.bind(this.roomTable).onActivated(table -> this.joinChosenRoom());
        controller.bind(JOIN_ID).onActivated(button -> this.joinChosenRoom());
        controller.bind(HOST_ID).onActivated(button -> this.openHostPopup());
        controller.bind(REFRESH_ID).onActivated(button -> this.refresh());
        controller.bind(BACK_ID).onActivated(button -> this.standard.showMenu());
    }

    /**
     * @return the dialog of the scene
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }

    /**
     * @return the rooms the table shows, in its order: the rooms of the last complete search that pass the filter ({@link RoomFilter#select})
     */
    public @NotNull List<@NotNull FoundRoom<LinkParticipant>> getShownRooms() {
        return this.shownRooms;
    }

    /**
     * @return the network of the scene's Beacon.Link session, or {@code null} before it opened, if it cannot open or after a room took it
     */
    public @Nullable LinkNetwork getNetwork() {
        return this.network;
    }

    /**
     * @return the open popup of the scene (the host popup or the password prompt), or {@code null} while none is open
     */
    public @Nullable UiLayer getPopup() {
        UiLayer shown = this.popup;

        return shown != null && this.standard.getClient().getLayers().contains(shown) ? shown : null;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Opens a session of the run's Beacon.Link unless one is open; the node line shows why none can be opened.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        if (this.network == null) {
            this.openSession();
        }
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Polls the session and shows its nodes; from the first time a node registered it, carries out the room list's searches, also while no
     * node is registered, shows the rooms that pass the filter and joins the launch's room if the first search that reaches a node finds it.
     * A session whose network fails is closed and shows why in the status line.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        LinkNetwork current = this.network;
        LinkRoomDirectory published = this.directory;

        if (current == null || published == null) {
            return;
        }

        BeaconLinkSession session = current.getSession();

        try {
            current.poll();
            published.poll();
        } catch (IOException exception) {
            LOGGER.warning("BEACON.LINK: {0}", exception.getMessage());

            this.close();
            this.status.setText(this.standard.getTexts().format(AppText.LAN_NO_ROOM_LIST, LanScene.describe(exception)));

            return;
        }

        boolean registered = session.getObservedAddress() != null;

        this.showNodes(session);
        this.layer.getController().get(HOST_ID, Widget.class).setEnabled(registered && !this.standard.getGames().getMaps().isEmpty());
        this.layer.getController().get(JOIN_ID, Widget.class).setEnabled(registered);

        RoomList<LinkParticipant> list = this.roomList;

        if (list == null) {
            if (registered) {
                this.roomList = new RoomList<>(published, NetworkClock.SYSTEM, SEARCH_INTERVAL_MILLIS);
            }

            return;
        }

        boolean completed = list.update();

        this.showRooms(list.getRooms());

        if (completed) {
            this.onSearchCompleted(list);
        }
    }

    /**
     * Hosts a room of the mod's games on the scene's session and publishes it at the session's nodes: the room rules of the mod's games
     * ({@link ModGames#createRoomRules}, whose room publishes its turn rate), one member per room slot, and the local player's name as the
     * host's name. The map becomes the newest recently hosted map. The room takes the session, also when it cannot be hosted.
     *
     * @param roomName the room's name in the room list
     * @param map      the room's map, one of the mod's
     * @param turnRate the room's turn rate, one of {@link NetworkGameSettings#getTurnRates()}
     * @param password the password a guest must give, empty for a public room
     * @return the created {@link RoomScene} instance of the room, which returns to this scene when it is left
     * @throws IOException              if the map cannot be read
     * @throws IllegalArgumentException if the mod has no such map, the map has no playing slot or a name does not fit the room list
     * @throws IllegalStateException    if the scene has no open session or the room cannot be published
     */
    public @NotNull RoomScene host(@NotNull String roomName, @NotNull MapReference map, int turnRate, @NotNull String password) throws IOException {
        ModRoomRules rules = this.standard.getGames().createRoomRules(this.settings);
        RoomState room = rules.createRoom(map, this.settings.createTurnBasedRules(turnRate));
        LinkRoomDirectory published = this.requireDirectory();
        LinkNetwork current = this.releaseSession();
        RoomSession<LinkParticipant> session = this.rooms.host(current, rules, room, this.standard.getMemberName(), password, published, roomName);

        RecentMaps.read(this.getRecentMapsFile()).add(map.getName());

        return new RoomScene(this.standard, session, this);
    }

    /**
     * Joins a room of the scene's session's room list. The room takes the session, also when it cannot be joined.
     *
     * @param room     the room, found by a search of the session
     * @param password the password of a private room, ignored for a public room
     * @return the created {@link RoomScene} instance of the room, which returns to this scene when it is left
     * @throws IllegalArgumentException if the room is the session's own
     * @throws IllegalStateException    if the scene has no open session or the session cannot reach the host
     */
    public @NotNull RoomScene join(@NotNull FoundRoom<LinkParticipant> room, @NotNull String password) {
        LinkRoomDirectory published = this.requireDirectory();
        LinkNetwork current = this.releaseSession();
        LinkRoomJoin join;

        try {
            join = published.join(room, password);
        } catch (RuntimeException exception) {
            current.close();

            throw exception;
        }

        return new RoomScene(this.standard, this.rooms.join(current, join, this.standard.getMemberName()), this);
    }

    /**
     * Opens a session of the run's Beacon.Link, its network and room directory; the node line shows why none can be opened.
     */
    private void openSession() {
        BeaconLink beaconLink = this.standard.getClient().getRun().getServices().findBeaconLink();
        AppTexts texts = this.standard.getTexts();

        if (beaconLink == null) {
            this.nodes.setText(texts.get(AppText.LINK_UNAVAILABLE));

            return;
        }

        try {
            LinkNetwork opened = new LinkNetwork(beaconLink.open());

            this.network   = opened;
            this.directory = new LinkRoomDirectory(opened);
        } catch (IOException | IllegalArgumentException exception) {
            this.nodes.setText(texts.format(AppText.LINK_NO_SESSION, LanScene.describe(exception)));
        }
    }

    private @NotNull LinkRoomDirectory requireDirectory() {
        LinkRoomDirectory current = this.directory;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The scene has no open Beacon.Link session.");
        }

        return current;
    }

    /**
     * Takes the session, its network and room directory from the scene, for a room that owns them from then on.
     *
     * @return the network of the session
     * @throws IllegalStateException if the scene has no open session
     */
    private @NotNull LinkNetwork releaseSession() {
        LinkNetwork current = this.network;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The scene has no open Beacon.Link session.");
        }

        this.network    = null;
        this.directory  = null;
        this.roomList   = null;
        this.shownRooms = List.of();

        return current;
    }

    private void fillFilter(@NotNull Locale locale) {
        String any = CommunityText.ANY.get(locale);
        List<String> players = new ArrayList<>();

        players.add(any);

        for (int count : PLAYER_COUNTS) {
            players.add(Integer.toString(count));
        }

        fill(this.latencyList, List.of(any, CommunityText.LATENCY_GOOD.get(locale), CommunityText.LATENCY_FAIR.get(locale)), 0);
        fill(this.playersList, players, 0);
        fill(this.closedList, List.of(CommunityText.SHOW.get(locale), CommunityText.HIDE.get(locale)), 0);
    }

    /**
     * Shows the session's nodes in the node line: why the session cannot reach Beacon.Link, that it connects, or how many nodes registered it,
     * with a note when direct connections will likely fail.
     */
    private void showNodes(@NotNull BeaconLinkSession session) {
        AppTexts texts = this.standard.getTexts();
        LinkFailure failure = session.getFailure();
        String text;

        if (failure != null) {
            text = failure.get(texts.getLocale());
        } else if (session.getObservedAddress() == null) {
            text = texts.get(AppText.LINK_CONNECTING);
        } else {
            List<LinkNode> all = session.getNodes();
            long registered = all.stream().filter(node -> node.getState() == LinkNodeState.REGISTERED).count();

            text = texts.format(AppText.LINK_CONNECTED, registered, all.size());

            if (session.getConnectivity() == LinkConnectivity.RESTRICTED) {
                text = text + NOTE_SEPARATOR + texts.get(AppText.LINK_RESTRICTED);
            }
        }

        if (!text.equals(this.nodes.getText())) {
            this.nodes.setText(text);
        }
    }

    /**
     * Shows the rooms of the last complete search that pass the filter as the dialog sets it.
     */
    private void showRooms(@NotNull List<@NotNull FoundRoom<LinkParticipant>> found) {
        int latency = this.latencyList.getSelection();
        int players = this.playersList.getSelection();

        this.filter.setQuery(this.searchInput.getText());
        this.filter.setWorstLatency(latency == GOOD_CHOICE ? LatencyClass.GOOD : latency == FAIR_CHOICE ? LatencyClass.FAIR : null);
        this.filter.setMaximumCapacity(players <= 0 ? RoomFilter.ANY_CAPACITY : PLAYER_COUNTS.get(players - 1));
        this.filter.setClosedRoomsShown(this.closedList.getSelection() != HIDE_CHOICE);

        List<FoundRoom<LinkParticipant>> selected = this.filter.select(found);
        List<TableRow> rows = new ArrayList<>(selected.size());

        for (FoundRoom<LinkParticipant> room : selected) {
            RoomDescription description = room.getDescription();
            List<String> cells = List.of(description.getRoomName(), description.getMapName(),
                                         description.getMemberCount() + "/" + description.getCapacity(),
                                         Integer.toString(this.settings.readTurnRate(description)), this.describeState(room));

            rows.add(new TableRow(cells, room.isJoinable() ? OPEN_COLOR : CLOSED_COLOR, room.getLatencyEstimate().getLatencyClass()));
        }

        this.shownRooms = selected;

        if (!rows.equals(this.roomTable.getRows())) {
            this.roomTable.setRows(rows);
        }
    }

    /**
     * Describes a room's state: of another version of the mod, started, full, private or open.
     */
    private @NotNull String describeState(@NotNull FoundRoom<LinkParticipant> room) {
        AppTexts texts = this.standard.getTexts();
        RoomDescription description = room.getDescription();

        if (room.getJoinRefusal() != null) {
            return CommunityText.OTHER_VERSION.get(texts.getLocale());
        }

        if (description.isStarted()) {
            return texts.get(AppText.LINK_STARTED);
        }

        if (description.getMemberCount() >= description.getCapacity()) {
            return texts.get(AppText.LINK_FULL);
        }

        return texts.get(room.isPrivate() ? AppText.LINK_PRIVATE : AppText.LINK_OPEN);
    }

    /**
     * Shows in the status line when the search could ask no node, and joins the launch's room if the search found it; a search that reached a
     * node and did not find it shows so and gives it up.
     */
    private void onSearchCompleted(@NotNull RoomList<LinkParticipant> list) {
        AppTexts texts = this.standard.getTexts();
        String searchFailed = texts.get(AppText.LAN_SEARCH_FAILED);
        JoinTarget wanted = this.pendingJoin;

        if (list.isFailed()) {
            this.status.setText(searchFailed);
        } else if (this.status.getText().equals(searchFailed)) {
            this.status.setText("");
        }

        if (wanted == null || list.isFailed()) {
            return;
        }

        this.pendingJoin = null;

        for (FoundRoom<LinkParticipant> room : list.getRooms()) {
            if (wanted.isBeaconLinkRoom(room)) {
                this.joinRoom(room);

                return;
            }
        }

        this.status.setText(texts.get(AppText.LINK_ROOM_GONE));
    }

    /**
     * Joins the selected room while the join button is enabled.
     */
    private void joinChosenRoom() {
        int selection = this.roomTable.getSelection();

        if (!this.layer.getController().get(JOIN_ID, Widget.class).isEnabled()) {
            return;
        }

        if (selection < 0 || selection >= this.shownRooms.size()) {
            this.status.setText(this.standard.getTexts().get(AppText.LAN_NO_ROOM));

            return;
        }

        this.joinRoom(this.shownRooms.get(selection));
    }

    /**
     * Joins a room that can be joined, a private one after its password prompt.
     */
    private void joinRoom(@NotNull FoundRoom<LinkParticipant> room) {
        AppTexts texts = this.standard.getTexts();

        if (this.getPopup() != null) {
            return;
        }

        if (!room.isJoinable()) {
            this.status.setText(texts.get(AppText.LINK_ROOM_CLOSED));

            return;
        }

        if (!room.isPrivate()) {
            this.joinRoom(room, NO_PASSWORD);

            return;
        }

        this.popup = StandardPrompt.openInput(this.standard, room.getDescription().getRoomName(), texts.get(AppText.LINK_PASSWORD), PASSWORD_LENGTH,
                                              password -> this.joinRoom(room, password));
    }

    private void joinRoom(@NotNull FoundRoom<LinkParticipant> room, @NotNull String password) {
        try {
            this.standard.getClient().getScenes().replace(this.join(room, password));
        } catch (UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            this.status.setText(this.standard.getTexts().format(AppText.LAN_JOIN_FAILED, LanScene.describe(exception)));

            if (this.network == null) {
                this.openSession();
            }
        }
    }

    /**
     * Opens the host popup: the room name (the local player's name), the maps with the recently hosted ones first, the turn rates with the
     * default chosen, public or private and the password, enabled for a private room.
     */
    private void openHostPopup() {
        List<MapReference> maps = this.listHostMaps();

        if (this.getPopup() != null || this.network == null || maps.isEmpty()) {
            return;
        }

        AppTexts texts = this.standard.getTexts();
        MenuLayerBuilder builder = new MenuLayerBuilder("link-host", this.standard.getLook().getTheme(), true, texts.get(AppText.LINK_HOST_TITLE));
        List<Integer> turnRates = this.settings.getTurnRates();
        TextInput roomName = builder.addInput(texts.get(AppText.LINK_ROOM_NAME), ROOM_NAME_LENGTH);
        ComboBox mapList = builder.addList(texts.get(AppText.SETUP_MAP));
        ComboBox turnRateList = builder.addList(texts.get(AppText.LINK_TURN_RATE));
        ComboBox accessList = builder.addList(texts.get(AppText.LINK_ACCESS));
        TextInput password = builder.addInput(texts.get(AppText.LINK_PASSWORD), PASSWORD_LENGTH);
        Label createStatus = builder.addText("");

        builder.addButton(texts.get(AppText.LAN_HOST));
        builder.addButton(texts.get(AppText.CANCEL));

        UiLayer created = builder.build();
        LayerController controller = created.getController();

        roomName.setId(ROOM_NAME_ID);
        roomName.setText(this.standard.getMemberName());
        password.setId(PASSWORD_ID);
        password.setEnabled(false);
        createStatus.setId(CREATE_STATUS_ID);
        fill(mapList, maps.stream().map(MapReference::getName).toList(), 0);
        fill(turnRateList, turnRates.stream().map(String::valueOf).toList(), turnRates.indexOf(this.settings.getDefaultTurnRate()));
        fill(accessList, List.of(texts.get(AppText.LINK_PUBLIC), texts.get(AppText.LINK_PRIVATE)), 0);

        controller.bind(accessList).onChanged(list -> password.setEnabled(list.getSelection() == PRIVATE_CHOICE));
        controller.bind(CREATE_ID).onActivated(button -> this.createRoom(created, maps));
        controller.bind(CANCEL_ID).onActivated(button -> this.closePopup());

        this.popup = created;
        this.standard.openPopup(created);
    }

    /**
     * Lists the maps of the host popup: the recently hosted maps the mod has, newest first, then the mod's other maps in its order.
     */
    private @NotNull List<@NotNull MapReference> listHostMaps() {
        List<MapReference> all = this.standard.getGames().getMaps();
        List<MapReference> maps = new ArrayList<>(all.size());

        for (String name : RecentMaps.read(this.getRecentMapsFile()).getMaps()) {
            for (MapReference map : all) {
                if (map.getName().equals(name) && !maps.contains(map)) {
                    maps.add(map);
                }
            }
        }

        for (MapReference map : all) {
            if (!maps.contains(map)) {
                maps.add(map);
            }
        }

        return maps;
    }

    private @NotNull Path getRecentMapsFile() {
        return this.standard.getClient().getRun().getContext().getFiles().resolve(RECENT_MAPS_FILE);
    }

    /**
     * Hosts the room of the host popup, which needs a name and, for a private room, a password; a failed host opens a new session.
     */
    private void createRoom(@NotNull UiLayer created, @NotNull List<@NotNull MapReference> maps) {
        AppTexts texts = this.standard.getTexts();
        LayerController controller = created.getController();
        String roomName = controller.get(ROOM_NAME_ID, TextInput.class).getText().strip();
        boolean privateRoom = controller.get(ACCESS_ID, ComboBox.class).getSelection() == PRIVATE_CHOICE;
        String password = privateRoom ? controller.get(PASSWORD_ID, TextInput.class).getText() : NO_PASSWORD;
        int map = Math.max(controller.get(MAP_ID, ComboBox.class).getSelection(), 0);
        int turnRate = Math.max(controller.get(TURN_RATE_ID, ComboBox.class).getSelection(), 0);
        Label createStatus = controller.get(CREATE_STATUS_ID, Label.class);

        if (roomName.isEmpty()) {
            createStatus.setText(texts.get(AppText.LINK_NO_NAME));

            return;
        }

        if (privateRoom && password.isEmpty()) {
            createStatus.setText(texts.get(AppText.LINK_NO_PASSWORD));

            return;
        }

        this.closePopup();

        try {
            this.standard.getClient().getScenes().replace(this.host(roomName, maps.get(map), this.settings.getTurnRates().get(turnRate), password));
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            this.status.setText(texts.format(AppText.LAN_HOST_FAILED, LanScene.describe(exception)));

            if (this.network == null) {
                this.openSession();
            }
        }
    }

    private void closePopup() {
        UiLayer shown = this.popup;

        this.popup = null;

        if (shown != null) {
            this.standard.closePopup(shown);
        }
    }

    /**
     * Searches the rooms again at once, or opens a new session after the last one failed or could not be opened.
     */
    private void refresh() {
        RoomList<LinkParticipant> list = this.roomList;

        if (list != null) {
            list.refresh();
        } else if (this.network == null) {
            this.openSession();
        }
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
     * @return {@code true} if the search input has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Closes its popup, and the session unless a room took it; opening the scene again or Refresh opens a new one.
     */
    @Override
    public void close() {
        LinkRoomDirectory published = this.directory;
        LinkNetwork current = this.network;

        this.closePopup();

        this.network    = null;
        this.directory  = null;
        this.roomList   = null;
        this.shownRooms = List.of();

        if (published != null) {
            published.close();
        }

        if (current != null) {
            current.close();
        }
    }
}

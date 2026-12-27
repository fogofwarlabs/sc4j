package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.*;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the engine default scene of the games on a local network, built in code: the local player's name ({@link StandardClient#getMemberName()}),
 * the map of a hosted room among the mod's maps, the rooms of the network ({@link RoomList} over a {@link LanRoomDirectory}) with their maps and
 * members, an address to join and a status line. Join joins the typed address ({@link JoinTarget#parse}), or the selected room without one, and a
 * double press on a room joins that room; Host, turned off for a mod without maps, hosts a room of the chosen map ({@link ModGames#createRoomRules},
 * one member per room slot, the default turn rate) and publishes it. Each shows the room in a {@link RoomScene}, which returns to this scene when it
 * is left. Refresh searches the rooms again at once, or opens the room list again after its network failed, and Back returns to the main menu. The
 * list follows the network while the scene is open; the status line shows why a join or a host failed, why the room list's network failed and when a
 * search could ask no address.
 * <p>
 * A hosted room's network binds the host address, by default the engine setting {@link EngineSettings#LAN_BIND_ADDRESS} (every interface when it is
 * empty) at {@link LanNetwork#DEFAULT_PORT}; the room list and a joined room's network bind any free port of the host address's interface, a joined
 * room's network the loopback interface for a loopback address. With a loopback host address the room list asks the host address only, otherwise
 * the loopback and broadcast addresses at the host address's port ({@link LanRoomDirectory#findBroadcastTargets}).
 */
public final class LanScene implements ClientScene {
    /**
     * The id of the join button.
     */
    public static final int JOIN_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the host button.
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
     * The id of the address input.
     */
    public static final int ADDRESS_ID = 4;

    private static final @NotNull Logger LOGGER = Logger.of(LanScene.class);

    private static final int ANY_PORT = 0;
    private static final @NotNull String NO_PASSWORD = "";
    private static final @NotNull String NO_ADDRESS = "";

    private static final int DIALOG_WIDTH = 520;
    private static final int DIALOG_MARGIN = 16;
    private static final int ROOM_ROWS = 6;
    private static final float @NotNull [] ROOM_COLUMNS = {0.45f, 0.35f, 0.2f};
    private static final int ADDRESS_LENGTH = 64;

    private static final int OPEN_COLOR = 0xFFFFFFFF;
    private static final int CLOSED_COLOR = 0x909090FF;

    /**
     * Returns the text of an exception for the status line: its message, or its class without one.
     */
    static @NotNull String describe(@NotNull Exception exception) {
        String message = exception.getMessage();

        return message != null ? message : exception.getClass().getSimpleName();
    }

    /**
     * Returns the host address of a value of the engine setting {@link EngineSettings#LAN_BIND_ADDRESS} at {@link LanNetwork#DEFAULT_PORT}.
     *
     * @param address an IPv4 address literal, or empty for every interface
     * @return the host address
     * @throws IllegalArgumentException if the address is no IPv4 address literal
     */
    static @NotNull InetSocketAddress createHostAddress(@NotNull String address) {
        if (address.isEmpty()) {
            return new InetSocketAddress(LanNetwork.DEFAULT_PORT);
        }

        return new InetSocketAddress(InetAddress.ofLiteral(address), LanNetwork.DEFAULT_PORT);
    }


    private final @NotNull StandardClient standard;
    private final @NotNull InetSocketAddress hostAddress;
    private final @NotNull List<@NotNull InetSocketAddress> queryTargets;

    private final @NotNull NetworkGameSettings settings;
    private final @NotNull RoomSessionFactory rooms;

    private final @NotNull ComboBox mapList;
    private final @NotNull TableBox roomTable;
    private final @NotNull TextInput addressInput;
    private final @NotNull Label status;
    private final @NotNull UiLayer layer;

    private @Nullable LanNetwork discoveryNetwork;
    private @Nullable LanRoomDirectory directory;
    private @Nullable RoomList<InetSocketAddress> roomList;
    private @NotNull List<@NotNull FoundRoom<InetSocketAddress>> shownRooms;

    /**
     * Creates a {@link LanScene} instance whose hosted rooms bind the address of the engine setting {@link EngineSettings#LAN_BIND_ADDRESS}, every
     * interface when it is empty, at {@link LanNetwork#DEFAULT_PORT}.
     *
     * @param standard the shared services of the default scenes
     */
    public LanScene(@NotNull StandardClient standard) {
        this(standard, createHostAddress(standard.getClient().getRun().getContext().getSettings().get(EngineSettings.LAN_BIND_ADDRESS)));
    }

    /**
     * Creates a {@link LanScene} instance.
     *
     * @param standard    the shared services of the default scenes
     * @param hostAddress the address a hosted room's network binds, port {@code 0} for any free port; its port is where the room list asks
     * @throws IllegalArgumentException if the host address is not resolved
     */
    public LanScene(@NotNull StandardClient standard, @NotNull InetSocketAddress hostAddress) {
        InetAddress hostInterface = hostAddress.getAddress();

        if (hostInterface == null) {
            throw Exceptions.newIllegalArgumentException("The host address {0} is not resolved.", hostAddress);
        }

        AppTexts texts = standard.getTexts();
        MenuLayerBuilder builder = new MenuLayerBuilder("lan", standard.getLook().getTheme(), false, texts.get(AppText.LAN_TITLE), DIALOG_WIDTH);
        List<String> roomHeaders = List.of(texts.get(AppText.LAN_ROOM), texts.get(AppText.FILES_MAP), texts.get(AppText.FILES_PLAYERS));

        this.standard     = standard;
        this.hostAddress  = hostAddress;
        this.queryTargets = hostInterface.isLoopbackAddress() ? List.of(hostAddress) : LanRoomDirectory.findBroadcastTargets(hostAddress.getPort());

        this.settings = new NetworkGameSettings(standard.getClient().getRun().getGameDefinition().getTickRate());
        this.rooms    = standard.createRoomSessionFactory(this.settings);

        builder.addValue(texts.get(AppText.LAN_NAME), standard.getMemberName());

        this.mapList      = builder.addList(texts.get(AppText.SETUP_MAP));
        this.roomTable    = builder.addTable(ROOM_ROWS, ROOM_COLUMNS, roomHeaders, false);
        this.addressInput = builder.addInput(texts.get(AppText.LAN_ADDRESS), ADDRESS_LENGTH);
        this.status       = builder.addText("");

        builder.addButton(texts.get(AppText.LAN_JOIN));
        builder.addButton(texts.get(AppText.LAN_HOST));
        builder.addButton(texts.get(AppText.LAN_REFRESH));
        builder.addButton(texts.get(AppText.BACK));

        this.layer = builder.build();

        this.discoveryNetwork = null;
        this.directory        = null;
        this.roomList         = null;
        this.shownRooms       = List.of();

        this.roomTable.setId(ROOMS_ID);
        this.addressInput.setId(ADDRESS_ID);
        this.status.setId(STATUS_ID);
        this.layer.setMargin(DIALOG_MARGIN);
        this.fillMaps();

        LayerController controller = this.layer.getController();

        controller.bind(this.roomTable).onActivated(table -> this.joinChosenRoom(NO_ADDRESS));
        controller.bind(JOIN_ID).onActivated(button -> this.joinChosenRoom(this.addressInput.getText().strip()));
        controller.bind(HOST_ID).onActivated(button -> this.hostChosenMap());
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
     * @return the rooms the table shows, in its order: the rooms of the last complete search, the joinable ones first
     */
    public @NotNull List<@NotNull FoundRoom<InetSocketAddress>> getShownRooms() {
        return this.shownRooms;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Opens the room list's network and directory unless they are open, and starts the first search; a network that cannot be opened shows in
     * the status line.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        if (this.directory == null) {
            this.openRoomList();
        }
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Carries out the room list's searches and shows the rooms of a complete search, and in the status line when the search could ask no
     * address. A room list whose network fails is closed and shows why in the status line.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        LanRoomDirectory current = this.directory;
        RoomList<InetSocketAddress> list = this.roomList;

        if (current == null || list == null) {
            return;
        }

        AppTexts texts = this.standard.getTexts();

        try {
            current.poll();
        } catch (IOException exception) {
            LOGGER.warning("ROOM LIST: {0}", exception.getMessage());

            this.close();
            this.status.setText(texts.format(AppText.LAN_NO_ROOM_LIST, describe(exception)));

            return;
        }

        boolean completed = list.update();

        this.showRooms(list.getRooms());

        if (!completed) {
            return;
        }

        String searchFailed = texts.get(AppText.LAN_SEARCH_FAILED);

        if (list.isFailed()) {
            this.status.setText(searchFailed);
        } else if (this.status.getText().equals(searchFailed)) {
            this.status.setText("");
        }
    }

    /**
     * Hosts a room of the mod's games on a map at the host address and publishes it in the network's room directory: the room rules of the mod's
     * games ({@link ModGames#createRoomRules}, whose room publishes its turn rate), one member per room slot
     * ({@link ModRoomRules#createRoom(MapReference, SessionRules)}), the default turn rate, and the local player's name as the host's and the
     * room's name.
     *
     * @param map the room's map, one of the mod's
     * @return the created {@link RoomScene} instance of the room, which returns to this scene when it is left
     * @throws IOException              if the host address cannot be bound or the map cannot be read
     * @throws IllegalArgumentException if the mod has no such map or its setup of the map has no playing slot
     * @throws IllegalStateException    if the room cannot be published
     */
    public @NotNull RoomScene host(@NotNull MapReference map) throws IOException {
        ModRoomRules rules = this.standard.getGames().createRoomRules(this.settings);
        String name = this.standard.getMemberName();
        RoomState room = rules.createRoom(map, this.settings.createTurnBasedRules(this.settings.getDefaultTurnRate()));
        LanNetwork network = LanNetwork.open(this.hostAddress);
        LanRoomDirectory published;

        try {
            published = new LanRoomDirectory(network, NetworkClock.SYSTEM, this.standard.getClient().getRun().getIdentity(), this.queryTargets);
        } catch (RuntimeException exception) {
            network.close();

            throw exception;
        }

        RoomSession<InetSocketAddress> session;

        try {
            session = this.rooms.host(network, rules, room, name, NO_PASSWORD, published, name);
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    published::close
            );

            throw exception;
        }

        return new RoomScene(this.standard, session, this);
    }

    /**
     * Joins a room on a new network: on the loopback interface for a host on it, else on the interface of the host address, at any free port.
     *
     * @param join the join of the room, from the room list or {@link RoomJoin#direct} at a typed address
     * @return the created {@link RoomScene} instance of the room, which returns to this scene when it is left
     * @throws IOException           if the network cannot be bound
     * @throws IllegalStateException if the network cannot reach the host
     */
    public @NotNull RoomScene join(@NotNull RoomJoin<InetSocketAddress> join) throws IOException {
        InetAddress hostInterface = join.getHost().getAddress();
        InetAddress localInterface = hostInterface != null && hostInterface.isLoopbackAddress() ? hostInterface : this.hostAddress.getAddress();
        LanNetwork network = LanNetwork.open(new InetSocketAddress(localInterface, ANY_PORT));

        return new RoomScene(this.standard, this.rooms.join(network, join, this.standard.getMemberName()), this);
    }

    /**
     * Opens the room list's network on the host address's interface at any free port, its directory and the room list, which starts its first
     * search; a network that cannot be opened shows in the status line.
     */
    private void openRoomList() {
        this.status.setText("");

        LanNetwork network;

        try {
            network = LanNetwork.open(new InetSocketAddress(this.hostAddress.getAddress(), ANY_PORT));
        } catch (IOException exception) {
            this.status.setText(this.standard.getTexts().format(AppText.LAN_NO_ROOM_LIST, describe(exception)));

            return;
        }

        try {
            LanRoomDirectory opened = new LanRoomDirectory(network, NetworkClock.SYSTEM, this.standard.getClient().getRun().getIdentity(),
                                                           this.queryTargets);

            this.discoveryNetwork = network;
            this.directory        = opened;
            this.roomList         = new RoomList<>(opened);
        } catch (RuntimeException exception) {
            network.close();

            throw exception;
        }
    }

    private void fillMaps() {
        List<String> names = new ArrayList<>();

        for (MapReference map : this.standard.getGames().getMaps()) {
            names.add(map.getName());
        }

        this.mapList.setEntries(names);
        this.mapList.setSelection(names.isEmpty() ? ComboBox.NO_SELECTION : 0);
        this.layer.getController().get(HOST_ID, Widget.class).setEnabled(!names.isEmpty());
    }

    private void showRooms(@NotNull List<@NotNull FoundRoom<InetSocketAddress>> found) {
        List<TableRow> rows = new ArrayList<>(found.size());

        for (FoundRoom<InetSocketAddress> room : found) {
            RoomDescription description = room.getDescription();
            String members = description.getMemberCount() + "/" + description.getCapacity();
            int color = room.isJoinable() && description.isOpen() ? OPEN_COLOR : CLOSED_COLOR;

            rows.add(new TableRow(List.of(description.getRoomName(), description.getMapName(), members), color, null));
        }

        this.shownRooms = found;

        if (!rows.equals(this.roomTable.getRows())) {
            this.roomTable.setRows(rows);
        }
    }

    /**
     * Joins a typed address, or the selected room if it is empty.
     */
    private void joinChosenRoom(@NotNull String typed) {
        AppTexts texts = this.standard.getTexts();
        int selection = this.roomTable.getSelection();
        RoomJoin<InetSocketAddress> join;

        try {
            if (!typed.isEmpty()) {
                InetSocketAddress address = JoinTarget.parse(typed).findAddress();

                if (address == null) {
                    this.status.setText(texts.format(AppText.LAN_JOIN_FAILED, typed));

                    return;
                }

                join = RoomJoin.direct(address, NO_PASSWORD);
            } else if (selection >= 0 && selection < this.shownRooms.size() && this.directory != null) {
                join = this.directory.join(this.shownRooms.get(selection), NO_PASSWORD);
            } else {
                this.status.setText(texts.get(AppText.LAN_NO_ROOM));

                return;
            }

            this.standard.getClient().getScenes().replace(this.join(join));
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            this.status.setText(texts.format(AppText.LAN_JOIN_FAILED, describe(exception)));
        }
    }

    private void hostChosenMap() {
        List<MapReference> maps = this.standard.getGames().getMaps();
        int selection = this.mapList.getSelection();

        if (selection < 0 || selection >= maps.size()) {
            return;
        }

        try {
            this.standard.getClient().getScenes().replace(this.host(maps.get(selection)));
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            this.status.setText(this.standard.getTexts().format(AppText.LAN_HOST_FAILED, describe(exception)));
        }
    }

    /**
     * Searches the rooms again at once, or opens the room list again after its network failed.
     */
    private void refresh() {
        RoomList<InetSocketAddress> list = this.roomList;

        if (list != null) {
            list.refresh();
        } else {
            this.openRoomList();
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
     * @return {@code true} if the address input has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Closes the room list's directory and network; opening the scene again or Refresh opens new ones.
     */
    @Override
    public void close() {
        LanRoomDirectory current = this.directory;
        LanNetwork network = this.discoveryNetwork;

        this.discoveryNetwork = null;
        this.directory        = null;
        this.roomList         = null;

        if (current != null) {
            current.close();
        }

        if (network != null) {
            network.close();
        }
    }
}

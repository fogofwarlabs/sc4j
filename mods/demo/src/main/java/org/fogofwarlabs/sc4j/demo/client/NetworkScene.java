package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.chat.CommunityText;
import org.fogofwarlabs.sc4j.demo.net.DemoLobby;
import org.fogofwarlabs.sc4j.demo.net.DemoNetworkSettings;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomDirectory;
import org.fogofwarlabs.sc4j.net.discovery.RoomSearch;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the demo's network screen on its tab of games on this computer: network games of two people on this computer, every socket on the
 * loopback address. Host opens a room with the first map, Join joins the room selected in the list of rooms or at the typed address, Refresh
 * searches the rooms again (the list shows the rooms of the last complete search, and a new search starts when one completes), the
 * Beacon.Link tab shows the games of the Beacon.Link nodes ({@link BeaconLinkScene}), and Back returns to the main menu. A room shows on
 * the room screen ({@link NetworkRoomScene}).
 */
public final class NetworkScene extends DemoMenuScene {
    /**
     * The pack id of the network screen's dialog.
     */
    public static final @NotNull String DIALOG = "network";

    /**
     * The id of the label that names the player: the account's name with its tag.
     */
    public static final int NAME_ID = 10;
    /**
     * The id of the address input.
     */
    public static final int ADDRESS_ID = 11;
    /**
     * The id of the room list.
     */
    public static final int ROOMS_ID = 12;
    /**
     * The id of the status line.
     */
    public static final int STATUS_ID = 13;

    /**
     * The id of the host button.
     */
    public static final int HOST_ID = 20;
    /**
     * The id of the join button.
     */
    public static final int JOIN_ID = 21;
    /**
     * The id of the refresh button.
     */
    public static final int REFRESH_ID = 22;
    /**
     * The id of the back button.
     */
    public static final int BACK_ID = 23;

    /**
     * The id of the tab of the games on this computer, on this screen and on the Beacon.Link screen.
     */
    public static final int LOCAL_TAB_ID = 30;
    /**
     * The id of the Beacon.Link tab, on this screen and on the Beacon.Link screen.
     */
    public static final int BEACON_LINK_TAB_ID = 31;

    private static final @NotNull Logger LOGGER = Logger.of(NetworkScene.class);

    private final @NotNull MainMenuScene menu;
    private final @NotNull DemoNetworkSettings settings;

    private @Nullable LanNetwork discoveryNetwork;
    private @Nullable LanRoomDirectory directory;

    private @Nullable RoomSearch<InetSocketAddress> search;
    private @NotNull List<@NotNull FoundRoom<InetSocketAddress>> shownRooms;

    /**
     * Creates a {@link NetworkScene} instance.
     *
     * @param demo     the demo's shared services
     * @param menu     the main menu the back button returns to
     * @param settings where the network games run
     */
    public NetworkScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull DemoNetworkSettings settings) {
        super(demo, DIALOG);

        this.menu     = menu;
        this.settings = settings;

        this.discoveryNetwork = null;
        this.directory        = null;

        this.search     = null;
        this.shownRooms = List.of();
    }

    /**
     * @return the rooms the list shows, in its order
     */
    public @NotNull List<@NotNull FoundRoom<InetSocketAddress>> getShownRooms() {
        return this.shownRooms;
    }

    /**
     * Called when the scene opened and its dialog is built: fills the dialog's controls and binds their handlers in its controller
     * ({@link #getController}). The default does nothing.
     * <p>
     * Fills the player's name and the address of the default lobby, opens the room directory and searches the rooms. A run without an
     * account has no Beacon.Link tab. Host opens a room, Join joins the selected or typed room, Refresh asks for the rooms, the Beacon.Link tab
     * shows the Beacon.Link games, Back returns to the main menu.
     */
    @Override
    protected void onOpened() {
        DemoClient demo = this.getDemo();
        LayerController controller = this.getController();
        boolean guest = demo.getAccount() == null;

        controller.get(NAME_ID, Label.class).setText(demo.getTaggedPlayerName());
        controller.get(ADDRESS_ID, TextInput.class).setText(DemoNetworkSettings.LOOPBACK + ':' + this.settings.getHostAddress().getPort());
        controller.get(STATUS_ID, Label.class).setText(guest ? CommunityText.NEEDS_ACCOUNT.get(demo.getLocale())
                                                             : "Host a game, or join one of this computer.");
        controller.get(BEACON_LINK_TAB_ID, Button.class).setEnabled(!guest);

        controller.bind(HOST_ID).onActivated(button -> this.host());
        controller.bind(JOIN_ID).onActivated(button -> this.join());
        controller.bind(REFRESH_ID).onActivated(button -> this.refresh());
        controller.bind(BEACON_LINK_TAB_ID)
                  .onActivated(button -> demo.getClient().getScenes().replace(new BeaconLinkScene(demo, this.menu, this.settings, "")));
        controller.bind(BACK_ID).onActivated(button -> this.menu.show());

        try {
            LanNetwork network = LanNetwork.open(this.settings.getJoinAddress());

            this.discoveryNetwork = network;
            this.directory        = new LanRoomDirectory(network, NetworkClock.SYSTEM, this.getDemo().getClient().getRun().getIdentity(),
                                                         List.of(this.settings.getHostAddress()));

            this.refresh();
        } catch (IOException exception) {
            this.showStatus("The room list is not available: " + exception.getMessage());
        }
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Carries out the room search, shows the rooms of a complete search and starts the next search.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        LanRoomDirectory current = this.directory;
        RoomSearch<InetSocketAddress> running = this.search;

        if (current == null || running == null) {
            return;
        }

        try {
            current.poll();
        } catch (IOException exception) {
            LOGGER.warning("ROOM LIST: {0}", exception.getMessage());

            return;
        }

        if (!running.isComplete()) {
            return;
        }

        List<FoundRoom<InetSocketAddress>> rooms = new ArrayList<>(running.getRooms());

        rooms.addAll(running.getOtherRooms());

        this.search = current.search();

        if (!rooms.equals(this.shownRooms)) {
            List<String> entries = new ArrayList<>(rooms.size());
            ListBox list = this.getController().get(ROOMS_ID, ListBox.class);
            int selection = list.getSelection();

            for (FoundRoom<InetSocketAddress> room : rooms) {
                entries.add(room.getDescription().getRoomName() + "  " + room.getDescription().getMemberCount() + '/' +
                            room.getDescription().getCapacity() + (room.isJoinable() ? "" : "  (closed)"));
            }

            this.shownRooms = rooms;
            list.setEntries(entries);
            list.setSelection(selection < entries.size() ? selection : entries.isEmpty() ? ListBox.NO_SELECTION : 0);
        }
    }

    private void host() {
        DemoClient demo = this.getDemo();
        MapReference map = demo.getMaps().getReferences().getFirst();

        try {
            DemoLobby<InetSocketAddress> lobby = DemoLobby.host(this.settings, demo.getClient().getRun().getIdentity(), demo.getGames(),
                                                                demo.getTaggedPlayerName(), DemoLobby.createRoomName(demo.getPlayerName()), map,
                                                                demo.getReplayFormat(), NetworkClock.SYSTEM, demo.getClient().getWork());

            demo.getClient().getScenes().replace(new NetworkRoomScene(demo, this.menu, this.settings, lobby));
        } catch (IOException | IllegalArgumentException exception) {
            this.showStatus("Cannot host: " + exception.getMessage());
        }
    }

    private void join() {
        DemoClient demo = this.getDemo();
        int selection = this.getController().get(ROOMS_ID, ListBox.class).getSelection();
        String typedAddress = this.getController().get(ADDRESS_ID, TextInput.class).getText();
        InetSocketAddress address;

        try {
            address = selection >= 0 && selection < this.shownRooms.size() ? this.shownRooms.get(selection).getHost()
                                                                           : JoinTarget.parse(typedAddress).findAddress();
        } catch (IllegalArgumentException exception) {
            this.showStatus(exception.getMessage());

            return;
        }

        if (address == null) {
            this.showStatus("Join Beacon.Link rooms on the Beacon.Link tab.");

            return;
        }

        try {
            DemoLobby<InetSocketAddress> lobby = DemoLobby.join(this.settings, demo.getClient().getRun().getIdentity(), demo.getGames(),
                                                                demo.getTaggedPlayerName(), address, demo.getReplayFormat(), NetworkClock.SYSTEM,
                                                                demo.getClient().getWork());

            demo.getClient().getScenes().replace(new NetworkRoomScene(demo, this.menu, this.settings, lobby));
        } catch (IOException exception) {
            this.showStatus("Cannot join " + address + ": " + exception.getMessage());
        }
    }

    private void refresh() {
        LanRoomDirectory current = this.directory;

        if (current != null) {
            this.search = current.search();
        }
    }

    private void showStatus(@NotNull String status) {
        this.getController().get(STATUS_ID, Label.class).setText(status);
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link SceneSwitcher#setRetainedScene}) only when the switcher closes, also if it never opened it. It closes no other
     * scene it never opened, such as a requested scene it never switched to or a scene that failed to open.
     * <p>
     * Releases the room directory and its socket.
     */
    @Override
    public void close() {
        LanRoomDirectory current = this.directory;
        LanNetwork network = this.discoveryNetwork;

        this.discoveryNetwork = null;
        this.directory        = null;
        this.search           = null;

        if (current != null) {
            current.close();
        }

        if (network != null) {
            network.close();
        }

        super.close();
    }
}

package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.RecentItems;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomNetwork;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyFailure;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyState;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomNetworkState;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Tests the engine default Beacon.Link scene with clients of a node on 127.0.0.1: the menu offers it only to a run with a Beacon.Link; a room hosted
 * from the host popup is listed with its map, members, turn rate and state, becomes a recent map, and a join launch joins it by its id, also after a
 * first search that reached no node, after a launch whose room is gone says so; both members get ready and the host's Start hands both rooms over to
 * the network game scene at the room's turn rate. A private room needs a password to be hosted, the search text hides it, a wrong password is refused
 * with the reason, and after Leave the scene opens a new session and joins with the right one.
 */
final class LinkSceneTest {
    private static final long NODE_SEED = 20261218L;
    private static final int PLAYER_COUNT = 2;
    private static final int PRIVATE_CHOICE = 1;

    private static final @NotNull String PASSWORD = "secret";
    private static final @NotNull String WRONG_PASSWORD = "guess";
    private static final @NotNull String NO_ROOM_SEARCH = "no such room";
    private static final @NotNull String GONE_ROOM_ID = "00.0";

    private static @NotNull PeerSocket openNode() throws IOException {
        return PeerSocket.open(ClientScenario.createNodeConfiguration(), IdentityKeyPair.generate(new SecureRandom()),
                               NetworkAddress.ofLoopback(LanClientScenario.ANY_PORT).toSocketAddress(), ProtocolClock.SYSTEM,
                               new SplittableRandom(NODE_SEED));
    }

    private static @NotNull LanClientScenario open(@NotNull Path storage, @NotNull PeerSocket node, @NotNull String accountName,
                                                   @NotNull LaunchRequest request) throws IOException, ModException {
        return new LanClientScenario(storage, true, request, NetworkAddress.of(node.getLocalAddress()), accountName);
    }

    private static boolean isRegistered(@NotNull LinkScene list) {
        LinkRoomNetwork network = list.findRoomNetwork();

        return network != null && network.getState() == RoomNetworkState.READY;
    }

    private static int countMembers(@NotNull RoomScene scene) {
        RoomState room = scene.getSession().getLobby().findRoom();

        return room == null ? 0 : room.getMembers().size();
    }

    private static boolean isPlaying(@NotNull LanClientScenario machine) {
        return machine.getClient().getScenes().findScene() instanceof NetworkGameScene;
    }

    private static @NotNull String readText(@NotNull UiLayer layer, int id) {
        return layer.getController().get(id, Label.class).getText();
    }

    private static @NotNull NetworkGameSettings createSettings(@NotNull LanClientScenario machine) {
        return new NetworkGameSettings(machine.getClient().getRun().getGameDefinition().getTickRate());
    }

    /**
     * Returns an offered turn rate other than the default one.
     */
    private static int findOtherTurnRate(@NotNull NetworkGameSettings settings) {
        return settings.getTurnRates().stream().filter(rate -> rate != settings.getDefaultTurnRate()).findFirst().orElseThrow();
    }

    /**
     * Opens the host popup of a registered list, chooses a turn rate and, with a password, a private room, and hosts the room.
     */
    private static @NotNull RoomScene host(@NotNull LanClientScenario host, @NotNull LinkScene list, int turnRate,
                                           @NotNull String password) throws IOException {
        host.click(list.getLayer(), LinkScene.HOST_ID);
        host.runFrame();

        UiLayer popup = list.findPopup();

        Assertions.assertNotNull(popup, "Host asks for the room first");

        LayerController controls = popup.getController();
        ComboBox access = controls.get(LinkScene.ACCESS_ID, ComboBox.class);
        TextInput passwordInput = controls.get(LinkScene.PASSWORD_ID, TextInput.class);

        Assertions.assertEquals(host.getStandard().getMemberName(), controls.get(LinkScene.ROOM_NAME_ID, TextInput.class).getText());
        Assertions.assertFalse(passwordInput.isEnabled(), "a public room has no password");

        controls.get(LinkScene.TURN_RATE_ID, ComboBox.class).setSelection(createSettings(host).getTurnRates().indexOf(turnRate));

        if (!password.isEmpty()) {
            popup.setFocused(access);
            host.press(Key.DOWN);
            Assertions.assertEquals(PRIVATE_CHOICE, access.getSelection());
            Assertions.assertTrue(passwordInput.isEnabled(), "a private room asks for its password");

            host.click(popup, LinkScene.CREATE_ID);
            Assertions.assertSame(popup, list.findPopup(), "a private room needs a password");
            Assertions.assertEquals(host.getStandard().getTexts().get(AppText.LINK_NO_PASSWORD), readText(popup, LinkScene.CREATE_STATUS_ID));

            passwordInput.setText(password);
        }

        host.click(popup, LinkScene.CREATE_ID);
        host.runFrame();
        Assertions.assertNull(list.findPopup());

        return host.requireScene(RoomScene.class);
    }

    /**
     * Starts a machine on a Beacon.Link scene and runs every machine until a node registered the scene's session.
     */
    private static void startList(@NotNull LanClientScenario machine, @NotNull LinkScene list, @NotNull PeerSocket node,
                                  @NotNull LanClientScenario @NotNull ... machines) throws IOException, ModException {
        machine.start(list);
        LanClientScenario.runUntil("the node registers the session", () -> isRegistered(list), () -> node.poll(0L), machines);
    }


    @Test
    void the_menu_offers_beacon_link_only_to_a_run_with_one(@TempDir @NotNull Path directory) throws IOException, ModException {
        LaunchRequest join = new LaunchRequest.Builder().setJoin(JoinTarget.ofBeaconLinkRoom(GONE_ROOM_ID)).build();

        try (PeerSocket node = openNode();
             LanClientScenario plain = new LanClientScenario(directory.resolve("plain"), true);
             LanClientScenario linked = open(directory.resolve("linked"), node, "Linked", LaunchRequest.CLIENT);
             LanClientScenario refused = new LanClientScenario(directory.resolve("refused"), true, join)) {
            plain.startDefaultClient();
            linked.startDefaultClient();

            StandardMenuScene plainMenu = plain.requireScene(StandardMenuScene.class);
            StandardMenuScene linkedMenu = linked.requireScene(StandardMenuScene.class);

            Assertions.assertFalse(plainMenu.getLayer().getController().get(StandardMenuScene.BEACON_LINK_ID, Widget.class).isEnabled());
            Assertions.assertTrue(linkedMenu.getLayer().getController().get(StandardMenuScene.BEACON_LINK_ID, Widget.class).isEnabled());

            linked.click(linkedMenu.getLayer(), StandardMenuScene.BEACON_LINK_ID);
            Assertions.assertInstanceOf(LinkScene.class, linked.getClient().getScenes().findPendingScene());
            Assertions.assertThrows(ModException.class, refused::startDefaultClient, "a run without Beacon.Link joins no Beacon.Link room");
        }
    }

    @Test
    void a_hosted_room_is_listed_and_a_join_launch_joins_it_and_starts_the_game(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                         ModException {
        LaunchRequest goneJoin = new LaunchRequest.Builder().setJoin(JoinTarget.ofBeaconLinkRoom(GONE_ROOM_ID)).build();

        try (PeerSocket node = openNode();
             LanClientScenario host = open(directory.resolve("host"), node, "Host", LaunchRequest.CLIENT);
             LanClientScenario lister = open(directory.resolve("lister"), node, "Lister", goneJoin)) {
            LanClientScenario.Poll pollNode = () -> node.poll(0L);
            NetworkGameSettings settings = createSettings(host);
            int turnRate = findOtherTurnRate(settings);
            AppTexts texts = host.getStandard().getTexts();
            LinkScene hostList = new LinkScene(host.getStandard());

            startList(host, hostList, node, host);
            Assertions.assertEquals(texts.format(AppText.LINK_CONNECTED, 1, 1), readText(hostList.getLayer(), LinkScene.NODES_ID));

            RoomScene hostRoom = host(host, hostList, turnRate, "");
            LocalFile recentMaps = host.getClient().getRun().getContext().getFiles().getFile(LinkScene.RECENT_MAPS_FILE);

            Assertions.assertEquals(List.of(host.getMap().getName()), RecentItems.read(recentMaps).getItems(), "the hosted map is a recent map");

            lister.startDefaultClient();

            LinkScene listerList = lister.requireScene(LinkScene.class);

            LanClientScenario.runUntil("the launch's room is not found", () -> readText(listerList.getLayer(), LinkScene.STATUS_ID)
                                               .equals(texts.get(AppText.LINK_ROOM_GONE)),
                                       pollNode, host, lister);
            LanClientScenario.runUntil("the list shows the room", () -> !listerList.getShownRooms().isEmpty(), pollNode, host, lister);

            FoundRoom<LinkParticipant> found = listerList.getShownRooms().getFirst();
            TableRow row = listerList.getLayer().getController().get(LinkScene.ROOMS_ID, TableBox.class).getRows().getFirst();

            Assertions.assertEquals(List.of(host.getStandard().getMemberName(), host.getMap().getName(), "1/" + PLAYER_COUNT,
                                            Integer.toString(turnRate), texts.get(AppText.LINK_OPEN)), row.getCells(),
                                    "the turn rate comes from the room's mod data");

            LaunchRequest join = new LaunchRequest.Builder().setJoin(JoinTarget.ofBeaconLinkRoom(found)).build();

            try (LanClientScenario joiner = open(directory.resolve("joiner"), node, "Joiner", join)) {
                joiner.startDefaultClient();

                LinkScene joinerList = joiner.requireScene(LinkScene.class);

                LanClientScenario.runUntil("the node registers the joiner", () -> isRegistered(joinerList), () -> {
                    if (!isRegistered(joinerList)) {
                        node.poll(0L);
                    }
                }, joiner);
                LanClientScenario.runUntil("the first search reaches no node", () -> readText(joinerList.getLayer(), LinkScene.STATUS_ID)
                                                   .equals(texts.get(AppText.LAN_SEARCH_FAILED)),
                                           joiner);
                LanClientScenario.runUntil("the launch joins the room", () -> joiner.getClient().getScenes().findScene() instanceof RoomScene,
                                           pollNode, host, lister, joiner);

                RoomScene joinerRoom = joiner.requireScene(RoomScene.class);

                LanClientScenario.runUntil("both machines are in the room", () -> countMembers(hostRoom) == PLAYER_COUNT &&
                                                                                  countMembers(joinerRoom) == PLAYER_COUNT,
                                           pollNode, host, joiner);

                joiner.click(joinerRoom.getLayer(), RoomScene.READY_ID);
                host.click(hostRoom.getLayer(), RoomScene.READY_ID);
                LanClientScenario.runUntil("everyone is ready", () -> hostRoom.getSession().isReadyToStart(), pollNode, host, joiner);
                host.runFrame();
                host.click(hostRoom.getLayer(), RoomScene.START_ID);
                LanClientScenario.runUntil("both machines play the game", () -> isPlaying(host) && isPlaying(joiner), pollNode, host, joiner);

                RoomSession<?> joinerSession = joiner.requireScene(NetworkGameScene.class).getRoom();
                NetworkGameStart<?> start = joinerSession.getNetworkGame().findStart();

                Assertions.assertSame(hostRoom.getSession(), host.requireScene(NetworkGameScene.class).getRoom(), "the room is handed over");
                Assertions.assertNotNull(start);

                TurnSchedule schedule = start.getRules().findTurnSchedule();

                Assertions.assertNotNull(schedule, "the game is turn-based");
                Assertions.assertEquals(settings.createSchedule(turnRate).getTicksPerTurn(), schedule.getTicksPerTurn(),
                                        "the game runs at the room's turn rate");
            }
        }
    }

    @Test
    void a_private_room_needs_its_password_and_refuses_a_wrong_one(@TempDir @NotNull Path directory) throws IOException, ModException {
        try (PeerSocket node = openNode();
             LanClientScenario host = open(directory.resolve("host"), node, "Host", LaunchRequest.CLIENT);
             LanClientScenario joiner = open(directory.resolve("joiner"), node, "Joiner", LaunchRequest.CLIENT)) {
            LanClientScenario.Poll pollNode = () -> node.poll(0L);
            AppTexts texts = joiner.getStandard().getTexts();
            LinkScene hostList = new LinkScene(host.getStandard());
            LinkScene joinerList = new LinkScene(joiner.getStandard());

            startList(host, hostList, node, host);

            RoomScene hostRoom = host(host, hostList, createSettings(host).getDefaultTurnRate(), PASSWORD);
            TableBox table = joinerList.getLayer().getController().get(LinkScene.ROOMS_ID, TableBox.class);
            TextInput search = joinerList.getLayer().getController().get(LinkScene.SEARCH_ID, TextInput.class);

            startList(joiner, joinerList, node, host, joiner);
            LanClientScenario.runUntil("the list shows the room", () -> !joinerList.getShownRooms().isEmpty(), pollNode, host, joiner);
            Assertions.assertEquals(texts.get(AppText.LINK_PRIVATE), table.getRows().getFirst().getCells().getLast());

            search.setText(NO_ROOM_SEARCH);
            joiner.runFrame();
            Assertions.assertTrue(joinerList.getShownRooms().isEmpty(), "the search text hides the room");

            search.setText("");
            joiner.runFrame();
            joiner.doublePress(joinerList.getLayer(), LinkScene.ROOMS_ID, 0);
            Assertions.assertNotNull(joinerList.findPopup(), "a private room asks for its password");

            joiner.type(WRONG_PASSWORD);
            joiner.press(Key.ENTER);
            joiner.runFrame();

            RoomScene refusedRoom = joiner.requireScene(RoomScene.class);

            LanClientScenario.runUntil("the wrong password is refused", () -> refusedRoom.getSession().getLobby().getLobbyState() ==
                                                                              LobbyState.REFUSED, pollNode, host, joiner);
            joiner.runFrame();

            LobbyFailure failure = refusedRoom.getSession().getLobby().findFailure();

            Assertions.assertNotNull(failure);
            Assertions.assertEquals(JoinRefusal.WRONG_PASSWORD, failure.findRefusal());
            Assertions.assertEquals(failure.describe(texts.getLocale()), readText(refusedRoom.getLayer(), RoomScene.STATUS_ID));

            joiner.click(refusedRoom.getLayer(), RoomScene.LEAVE_ID);
            joiner.runFrame();
            Assertions.assertSame(joinerList, joiner.requireScene(LinkScene.class), "Leave shows the room list again");
            LanClientScenario.runUntil("the list opens a new session and shows the room", () -> isRegistered(joinerList) &&
                                                                                                !joinerList.getShownRooms().isEmpty(),
                                       pollNode, host, joiner);

            table.setSelection(0);
            joiner.click(joinerList.getLayer(), LinkScene.JOIN_ID);
            joiner.type(PASSWORD);
            joiner.press(Key.ENTER);
            joiner.runFrame();

            RoomScene joinerRoom = joiner.requireScene(RoomScene.class);

            LanClientScenario.runUntil("the right password joins the room", () -> countMembers(hostRoom) == PLAYER_COUNT &&
                                                                                  countMembers(joinerRoom) == PLAYER_COUNT,
                                       pollNode, host, joiner);
        }
    }
}

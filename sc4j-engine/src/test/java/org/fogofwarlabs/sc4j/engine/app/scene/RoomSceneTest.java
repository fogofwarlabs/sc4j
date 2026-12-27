package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.net.AddressCodec;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the engine default room scene with two clients on 127.0.0.1: the joiner receives the host's map, chooses its faction and chats, a
 * failed chat line shows until the next one is sent, both get ready, Ready then takes the flag back, and the host's Start starts the game on
 * both machines with the chosen factions and hands each room over to the network game scene, while a joiner whose host left shows why the room
 * ended and Leave shows the scene the room came from.
 */
final class RoomSceneTest {
    private static final int ANY_PORT = 0;
    private static final int PLAYER_COUNT = 2;
    private static final int HOST_SLOT = 0;
    private static final int JOINER_SLOT = 1;

    private static final @NotNull String GREETING = "good luck";
    private static final @NotNull String SEND_FAILURE = "The link is down.";

    /**
     * Holds a local network whose sends fail while it is told to fail.
     */
    private static final class FailingNetwork implements GameNetwork<InetSocketAddress> {
        /**
         * Carries the datagrams of one port of the network.
         */
        private final class FailingLink implements DatagramLink<InetSocketAddress> {
            private final @NotNull DatagramLink<InetSocketAddress> link;

            private FailingLink(@NotNull DatagramLink<InetSocketAddress> link) {
                this.link = link;
            }

            @Override
            public int getMaximumDatagramLength() {
                return this.link.getMaximumDatagramLength();
            }


            @Override
            public void send(@NotNull ByteBuffer datagram, @NotNull InetSocketAddress target) throws IOException {
                if (FailingNetwork.this.failing) {
                    throw Exceptions.newIOException(SEND_FAILURE);
                }

                this.link.send(datagram, target);
            }

            @Override
            public @Nullable InetSocketAddress receive(@NotNull ByteBuffer buffer) throws IOException {
                return this.link.receive(buffer);
            }

            @Override
            public void close() throws IOException {
                this.link.close();
            }
        }

        private final @NotNull LanNetwork network;

        private boolean failing;

        private FailingNetwork(@NotNull LanNetwork network) {
            this.network = network;

            this.failing = false;
        }

        @Override
        public @NotNull InetSocketAddress getLocalAddress() {
            return this.network.getLocalAddress();
        }

        @Override
        public @NotNull AddressCodec<InetSocketAddress> getAddressCodec() {
            return this.network.getAddressCodec();
        }

        @Override
        public @NotNull PeerReachability<InetSocketAddress> getReachability() {
            return this.network.getReachability();
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.network.getMaximumDatagramLength();
        }

        @Override
        public boolean isAuthenticated() {
            return this.network.isAuthenticated();
        }

        private void setFailing(boolean failing) {
            this.failing = failing;
        }


        @Override
        public @NotNull DatagramLink<InetSocketAddress> openPort(int port) {
            return new FailingLink(this.network.openPort(port));
        }

        @Override
        public void poll() throws IOException {
            this.network.poll();
        }

        @Override
        public void close() {
            this.network.close();
        }
    }

    /**
     * Holds a host and a joiner whose room scenes show the same room, and the joiner's network.
     */
    private static final class Room {
        private final @NotNull RoomScene host;
        private final @NotNull RoomScene joiner;
        private final @NotNull FailingNetwork joinerNetwork;

        private Room(@NotNull RoomScene host, @NotNull RoomScene joiner, @NotNull FailingNetwork joinerNetwork) {
            this.host          = host;
            this.joiner        = joiner;
            this.joinerNetwork = joinerNetwork;
        }
    }

    /**
     * Hosts a room from a room list of the host and joins it at its address from the joiner on a network that fails when it is told to, until
     * the joiner is in the room with its map; the joiner's Leave shows a room list.
     */
    private static @NotNull Room meet(@NotNull LanClientScenario host, @NotNull LanClientScenario joiner) throws IOException, ModException {
        LanScene hostList = host.createLanScene(ANY_PORT);

        host.start(hostList);
        host.click(hostList.getLayer(), LanScene.HOST_ID);
        host.runFrame();

        RoomScene hostRoom = host.requireScene(RoomScene.class);
        InetSocketAddress address = Assertions.assertInstanceOf(InetSocketAddress.class, hostRoom.getSession().getNetwork().getLocalAddress());
        StandardClient standard = joiner.getStandard();
        NetworkGameSettings settings = new NetworkGameSettings(joiner.getClient().getRun().getGameDefinition().getTickRate());
        FailingNetwork network = new FailingNetwork(LanNetwork.open(new InetSocketAddress(LanClientScenario.LOOPBACK, ANY_PORT)));
        RoomSession<InetSocketAddress> session = standard.createRoomSessionFactory(settings).join(network, RoomJoin.direct(address, ""),
                                                                                                  standard.getMemberName());

        joiner.start(new RoomScene(standard, session, joiner.createLanScene(ANY_PORT)));

        RoomScene joinerRoom = joiner.requireScene(RoomScene.class);

        LanClientScenario.runUntil("the joiner is in the room with the map", () -> {
            RoomMember local = joinerRoom.getSession().getLobby().getLocalMember();

            return local != null && local.getMapState() == LobbyMapState.PRESENT && findMembers(hostRoom).size() == PLAYER_COUNT;
        }, host, joiner);

        return new Room(hostRoom, joinerRoom, network);
    }

    private static @NotNull List<@NotNull RoomMember> findMembers(@NotNull RoomScene scene) {
        RoomState room = scene.getSession().getLobby().getRoom();

        return room == null ? List.of() : room.getMembers();
    }

    private static @Nullable Faction findFaction(@NotNull RoomScene scene, int slotIndex) {
        RoomState room = scene.getSession().getLobby().getRoom();
        RoomSlot slot = room == null ? null : room.findSlot(slotIndex);

        return slot == null ? null : slot.getFaction();
    }

    private static @NotNull String readStatus(@NotNull RoomScene scene) {
        return scene.getLayer().getController().get(RoomScene.STATUS_ID, Label.class).getText();
    }

    private static int readTick(@NotNull RoomScene scene) {
        Game game = scene.getSession().getNetworkGame().getGame();

        return game == null ? 0 : game.getClock().getTick();
    }

    /**
     * Reads the distinct factions of the loading pictures a machine's look drew, in drawing order.
     */
    private static @NotNull List<@Nullable Faction> readLoadingPictures(@NotNull LanClientScenario machine) {
        StandardClientScenario.FontLook look = (StandardClientScenario.FontLook) machine.getStandard().getLook();

        return look.getLoadingPictures().stream().distinct().toList();
    }

    private static @NotNull PlayerSlot findPlayer(@NotNull GameSetup setup, int slotIndex) {
        return setup.getPlayers().stream().filter(slot -> slot.getSlotIndex() == slotIndex).findFirst().orElseThrow();
    }


    @Test
    void members_choose_a_faction_chat_get_ready_and_the_host_starts_the_game(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                       ModException {
        try (LanClientScenario host = new LanClientScenario(directory.resolve("host"), true);
             LanClientScenario joiner = new LanClientScenario(directory.resolve("joiner"), false)) {
            Room room = meet(host, joiner);
            AppTexts texts = host.getStandard().getTexts();
            LayerController hostControls = room.host.getLayer().getController();
            LayerController joinerControls = room.joiner.getLayer().getController();
            Faction raiders = joiner.getContent().getRaiders();

            Assertions.assertTrue(joiner.getLobbyMaps().hasMap(host.getMap()), "the joiner keeps the host's map");
            Assertions.assertTrue(hostControls.get(RoomScene.START_ID, Widget.class).isVisible(), "the host starts the game");
            Assertions.assertFalse(joinerControls.get(RoomScene.START_ID, Widget.class).isVisible(), "a joiner does not start the game");
            Assertions.assertEquals(texts.get(AppText.ROOM_WAITING_PLAYERS), readStatus(room.host));
            Assertions.assertEquals(texts.get(AppText.ROOM_WAITING_HOST), readStatus(room.joiner));
            Assertions.assertEquals(host.getMap().getName(), joinerControls.get(RoomScene.MAP_ID, Label.class).getText());

            List<Faction> factions = joiner.getClient().getRun().getGameDefinition().getContentDefinition().getTypes(Faction.KIND).getTypes();

            room.joiner.getLayer().setFocused(joinerControls.get(MenuLayerUtils.FIRST_LIST_ID, ComboBox.class));

            for (int step = 0; step <= factions.indexOf(raiders); step++) {
                joiner.press(Key.DOWN);
            }

            LanClientScenario.runUntil("the joiner's faction reaches the host", () -> findFaction(room.host, JOINER_SLOT) != null &&
                                                                                      findFaction(room.joiner, JOINER_SLOT) != null,
                                       host, joiner);

            TableRow joinerRow = hostControls.get(RoomScene.MEMBERS_ID, TableBox.class).getRows().get(JOINER_SLOT);

            Assertions.assertEquals(List.of(BeaconLink.GUEST_NAME, Integer.toString(JOINER_SLOT + 1),
                                            host.getStandard().getLook().getNames().getName(host.getContent().getRaiders()),
                                            texts.get(AppText.ROOM_NOT_READY)), joinerRow.getCells());

            TextInput chatInput = joinerControls.get(RoomScene.CHAT_INPUT_ID, TextInput.class);
            String line = texts.format(AppText.ROOM_CHAT_LINE, BeaconLink.GUEST_NAME, GREETING);

            room.joiner.getLayer().setFocused(chatInput);
            joiner.type(GREETING);
            room.joinerNetwork.setFailing(true);
            joiner.press(Key.ENTER);
            room.joinerNetwork.setFailing(false);
            LanClientScenario.runUntil("the resent chat line reaches the host", () -> hostControls.get(RoomScene.CHAT_ID, ChatLogBox.class)
                                                                                                  .getTexts().contains(line), host, joiner);
            Assertions.assertEquals(texts.format(AppText.ROOM_FAILED, SEND_FAILURE), readStatus(room.joiner),
                                    "a failed send shows until the next action succeeds");
            Assertions.assertEquals(GREETING, chatInput.getText(), "a failed send keeps the input");

            joiner.press(Key.ENTER);
            joiner.runFrame();
            Assertions.assertEquals(texts.get(AppText.ROOM_WAITING_HOST), readStatus(room.joiner), "a sent line replaces the failure");
            Assertions.assertEquals("", chatInput.getText(), "Send empties the input");

            Button joinerReady = joinerControls.get(RoomScene.READY_ID, Button.class);
            String notReady = texts.get(AppText.ROOM_NOT_READY);

            Assertions.assertEquals(texts.get(AppText.ROOM_READY), joinerReady.getText());

            joiner.click(room.joiner.getLayer(), RoomScene.READY_ID);
            host.click(room.host.getLayer(), RoomScene.READY_ID);
            LanClientScenario.runUntil("everyone is ready", () -> room.host.getSession().isReadyToStart(), host, joiner);
            LanClientScenario.runUntil("the joiner's Ready takes the flag back", () -> joinerReady.getText().equals(notReady), host, joiner);
            host.runFrame();
            Assertions.assertEquals(texts.get(AppText.ROOM_EVERYONE_READY), readStatus(room.host));
            Assertions.assertTrue(hostControls.get(RoomScene.START_ID, Widget.class).isEnabled());

            host.click(room.host.getLayer(), RoomScene.START_ID);
            LanClientScenario.runUntil("the game starts on both machines", () -> room.host.getSession().getNetworkGame().isStarted() &&
                                                                                 room.joiner.getSession().getNetworkGame().isStarted(),
                                       host, joiner);
            joiner.runFrame();

            NetworkGameStart<?> hostStart = room.host.getSession().getNetworkGame().getStart();
            NetworkGameStart<?> joinerStart = room.joiner.getSession().getNetworkGame().getStart();

            Assertions.assertNotNull(hostStart);
            Assertions.assertNotNull(joinerStart);
            Assertions.assertEquals(hostStart.getSetup().getSeed(), joinerStart.getSetup().getSeed(), "both machines play the same game");
            Assertions.assertSame(raiders, findPlayer(joinerStart.getSetup(), JOINER_SLOT).getFaction(), "the joiner plays its chosen faction");
            Assertions.assertSame(joiner.getContent().getWardens(), findPlayer(joinerStart.getSetup(), HOST_SLOT).getFaction(),
                                  "a slot without a chosen faction plays the mod's");
            Assertions.assertEquals(texts.get(AppText.ROOM_STARTED), readStatus(room.host));
            Assertions.assertEquals(texts.get(AppText.ROOM_STARTED), readStatus(room.joiner));

            LanClientScenario.runUntil("both machines load and open the network game scene",
                                       () -> host.getClient().getScenes().getScene() instanceof NetworkGameScene &&
                                             joiner.getClient().getScenes().getScene() instanceof NetworkGameScene,
                                       host, joiner);

            Assertions.assertSame(room.host.getSession(), host.requireScene(NetworkGameScene.class).getRoom(),
                                  "the host's room arrives in the network game scene");
            Assertions.assertSame(room.joiner.getSession(), joiner.requireScene(NetworkGameScene.class).getRoom(),
                                  "the joiner's room arrives in the network game scene");
            Assertions.assertEquals(List.of(host.getContent().getWardens()), readLoadingPictures(host),
                                    "the host's loading scene shows the picture of the host's faction");
            Assertions.assertEquals(List.of(raiders), readLoadingPictures(joiner), "the joiner's loading scene shows the picture of its own faction");
            LanClientScenario.runUntil("the handed over rooms play the game", () -> readTick(room.host) > 0 && readTick(room.joiner) > 0, host,
                                       joiner);
        }
    }

    @Test
    void a_member_whose_host_left_sees_why_and_leave_shows_the_room_list(@TempDir @NotNull Path directory) throws IOException, ModException {
        try (LanClientScenario host = new LanClientScenario(directory.resolve("host"), true);
             LanClientScenario joiner = new LanClientScenario(directory.resolve("joiner"), false)) {
            Room room = meet(host, joiner);
            RoomSession<?> joinerSession = room.joiner.getSession();
            AppTexts texts = joiner.getStandard().getTexts();

            host.click(room.host.getLayer(), RoomScene.LEAVE_ID);
            host.runFrame();
            host.requireScene(LanScene.class);

            LanClientScenario.runUntil("the joiner hears that the room ended", () -> {
                LobbyState state = joinerSession.getLobby().getLobbyState();

                return state == LobbyState.CLOSED || state == LobbyState.REFUSED;
            }, host, joiner);
            joiner.runFrame();

            LobbyFailure failure = joinerSession.getLobby().getFailure();
            String reason = failure != null ? failure.describe(texts.getLocale()) : texts.get(AppText.ROOM_CLOSED);

            Assertions.assertEquals(reason, readStatus(room.joiner));
            Assertions.assertFalse(room.joiner.getLayer().getController().get(RoomScene.READY_ID, Widget.class).isEnabled(),
                                   "an ended room takes no ready flag");

            joiner.click(room.joiner.getLayer(), RoomScene.LEAVE_ID);
            joiner.runFrame();
            joiner.requireScene(LanScene.class);
        }
    }
}

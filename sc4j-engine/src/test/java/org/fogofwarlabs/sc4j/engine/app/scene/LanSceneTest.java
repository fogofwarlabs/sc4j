package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the engine default room list of a local network with two clients on 127.0.0.1: a hosted room shows in the other client's list with its map
 * and members and joins from there by a double press, whatever address is typed, a typed address joins its room, an address that names no room shows
 * why it cannot be joined, a mod without maps hosts nothing, a taken port shows why it cannot be hosted, Refresh finds a room hosted after the list
 * opened, and the bind address setting picks the host address.
 */
final class LanSceneTest {
    private static final int ANY_PORT = 0;
    private static final int PLAYER_COUNT = 2;

    private static final @NotNull String BAD_ADDRESS = "no-port";

    private static int countMembers(@NotNull RoomSession<?> session) {
        RoomState room = session.getLobby().getRoom();

        return room == null ? 0 : room.getMembers().size();
    }

    /**
     * Hosts a room of Twin Rocks from a room list of the host and returns its scene.
     */
    private static @NotNull RoomScene host(@NotNull LanClientScenario host) throws IOException, ModException {
        LanScene list = host.createLanScene(ANY_PORT);

        host.start(list);
        host.click(list.getLayer(), LanScene.HOST_ID);
        host.runFrame();

        return host.requireScene(RoomScene.class);
    }

    private static @NotNull InetSocketAddress findAddress(@NotNull RoomScene room) {
        return Assertions.assertInstanceOf(InetSocketAddress.class, room.getSession().getNetwork().getLocalAddress());
    }

    private static @NotNull String readStatus(@NotNull LanScene list) {
        return list.getLayer().getController().get(LanScene.STATUS_ID, Label.class).getText();
    }


    @Test
    void a_hosted_room_shows_in_the_room_list_and_joins_from_it(@TempDir @NotNull Path directory) throws IOException, ModException {
        try (LanClientScenario host = new LanClientScenario(directory.resolve("host"), true);
             LanClientScenario joiner = new LanClientScenario(directory.resolve("joiner"), false)) {
            RoomScene hostRoom = host(host);
            InetSocketAddress hostAddress = findAddress(hostRoom);
            LanScene list = joiner.createLanScene(hostAddress.getPort());

            joiner.start(list);
            LanClientScenario.runUntil("the room list shows the room", () -> !list.getShownRooms().isEmpty(), host, joiner);

            FoundRoom<InetSocketAddress> found = list.getShownRooms().getFirst();
            TableBox table = list.getLayer().getController().get(LanScene.ROOMS_ID, TableBox.class);
            TableRow row = table.getRows().getFirst();

            Assertions.assertTrue(found.isJoinable(), "the room runs the same mod");
            Assertions.assertEquals(List.of(BeaconLink.GUEST_NAME, host.getMap().getName(), "1/" + PLAYER_COUNT), row.getCells());

            list.getLayer().getController().get(LanScene.ADDRESS_ID, TextInput.class).setText(BAD_ADDRESS);
            joiner.doublePress(list.getLayer(), LanScene.ROOMS_ID, 0);
            joiner.runFrame();

            RoomScene joinerRoom = joiner.requireScene(RoomScene.class);

            LanClientScenario.runUntil("the host's room holds both members", () -> countMembers(hostRoom.getSession()) == PLAYER_COUNT &&
                                                                                   countMembers(joinerRoom.getSession()) == PLAYER_COUNT,
                                       host, joiner);
        }
    }

    @Test
    void a_typed_address_joins_its_room_and_an_address_without_a_port_shows_why_not(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                             ModException {
        try (LanClientScenario host = new LanClientScenario(directory.resolve("host"), true);
             LanClientScenario joiner = new LanClientScenario(directory.resolve("joiner"), false)) {
            RoomScene hostRoom = host(host);
            InetSocketAddress hostAddress = findAddress(hostRoom);
            LanScene list = joiner.createLanScene(ANY_PORT);
            AppTexts texts = joiner.getStandard().getTexts();
            TextInput address = list.getLayer().getController().get(LanScene.ADDRESS_ID, TextInput.class);

            joiner.start(list);
            joiner.press(Key.ENTER);
            Assertions.assertEquals(texts.get(AppText.LAN_NO_ROOM), readStatus(list), "a join without a room or an address asks for one");

            joiner.type(BAD_ADDRESS);
            joiner.press(Key.ENTER);
            joiner.runFrame();
            Assertions.assertSame(list, joiner.getClient().getScenes().getScene(), "a bad address joins nothing");
            Assertions.assertTrue(readStatus(list).startsWith(texts.format(AppText.LAN_JOIN_FAILED, "")),
                                  "the status says why the address cannot be joined");

            address.setText("");
            joiner.type(LanClientScenario.LOOPBACK + ":" + hostAddress.getPort());
            joiner.press(Key.ENTER);
            joiner.runFrame();

            RoomScene joinerRoom = joiner.requireScene(RoomScene.class);

            LanClientScenario.runUntil("both machines are in the room", () -> countMembers(hostRoom.getSession()) == PLAYER_COUNT &&
                                                                              countMembers(joinerRoom.getSession()) == PLAYER_COUNT,
                                       host, joiner);
        }
    }

    @Test
    void rooms_need_maps_and_a_free_port_and_refresh_finds_a_new_room(@TempDir @NotNull Path directory) throws IOException, ModException {
        try (LanClientScenario host = new LanClientScenario(directory.resolve("host"), true);
             LanClientScenario joiner = new LanClientScenario(directory.resolve("joiner"), false)) {
            AppTexts texts = host.getStandard().getTexts();
            LanScene hostList;
            LanScene joinerList;
            int port;

            try (LanNetwork taken = LanNetwork.open(new InetSocketAddress(LanClientScenario.LOOPBACK, ANY_PORT))) {
                port       = taken.getLocalAddress().getPort();
                hostList   = host.createLanScene(port);
                joinerList = joiner.createLanScene(port);

                joiner.start(joinerList);
                Assertions.assertFalse(joinerList.getLayer().getController().get(LanScene.HOST_ID, Widget.class).isEnabled(),
                                       "a mod without maps hosts nothing");

                host.start(hostList);
                host.click(hostList.getLayer(), LanScene.HOST_ID);
                host.runFrame();
                Assertions.assertSame(hostList, host.getClient().getScenes().getScene(), "a taken port hosts nothing");
                Assertions.assertTrue(readStatus(hostList).startsWith(texts.format(AppText.LAN_HOST_FAILED, "")),
                                      "the status says why the room cannot be hosted");
            }

            host.click(hostList.getLayer(), LanScene.HOST_ID);
            host.runFrame();

            RoomScene hostRoom = host.requireScene(RoomScene.class);

            Assertions.assertEquals(port, findAddress(hostRoom).getPort());

            joiner.click(joinerList.getLayer(), LanScene.REFRESH_ID);
            LanClientScenario.runUntil("the refreshed list shows the new room", () -> !joinerList.getShownRooms().isEmpty(), host, joiner);
        }
    }

    @Test
    void create_host_address_should_bind_every_interface_or_the_set_address_at_the_default_port() {
        Assertions.assertEquals(new InetSocketAddress(LanNetwork.DEFAULT_PORT), LanScene.createHostAddress(""));
        Assertions.assertEquals(new InetSocketAddress(LanClientScenario.LOOPBACK, LanNetwork.DEFAULT_PORT), LanScene.createHostAddress("127.0.0.1"));
    }
}

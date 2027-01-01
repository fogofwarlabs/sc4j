package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomNetwork;
import org.fogofwarlabs.sc4j.net.discovery.RoomConnection;
import org.fogofwarlabs.sc4j.net.discovery.RoomNetworkState;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that a run keeps the replays and the saved games of its mod in the folders of the storage, and opens the rooms of the local network at the
 * address of the settings.
 */
final class ModRunTest {
    private static final @NotNull String LOOPBACK = "127.0.0.1";
    private static final int ROOM_PORT = 40_000;

    /**
     * Recognizes the files that start with its name.
     */
    private static final class NamedFormat implements GameFileFormat<GameFileSummary> {
        private final @NotNull String name;

        private NamedFormat(@NotNull String name) {
            this.name = name;
        }

        @Override
        public @NotNull String getName() {
            return this.name;
        }

        @Override
        public @NotNull String getFileExtension() {
            return this.name;
        }

        @Override
        public boolean matches(byte @NotNull [] contents) {
            return new String(contents).startsWith(this.name);
        }

        @Override
        public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) {
            return new GameFileSummary(this.name, 0, 0);
        }
    }


    @Test
    void replays_and_saves_should_be_stored_in_their_folders_with_their_formats(@TempDir @NotNull Path directory) throws IOException, ModException {
        try (ModHost host = ClientLaunchScenario.openHost(directory, List.of(new NamedFormat("replay")), List.of(new NamedFormat("save")))) {
            ModRun run = host.getRun();
            ModFiles files = run.getContext().getFiles();
            LocalFile replay = run.getReplays().store("replay".getBytes(), "first");
            LocalFile save = run.getSaves().store("save".getBytes(), "first");

            Assertions.assertEquals(files.getReplaysFolder().getFile("first.replay"), replay);
            Assertions.assertEquals(files.getSavesFolder().getFile("first.save"), save);
            Assertions.assertThrows(IllegalArgumentException.class, () -> run.getSaves().store("replay".getBytes()));
        }
    }

    @Test
    void create_lan_rooms_should_use_the_address_of_the_settings(@TempDir @NotNull Path directory) throws IOException, ModException {
        try (ModHost host = ClientLaunchScenario.openHost(directory, List.of())) {
            ModRun run = host.getRun();

            run.getContext().getSettings().set(EngineSettings.LAN_BIND_ADDRESS, LOOPBACK);

            try (LanRoomNetwork rooms = run.createLanRooms();
                 RoomConnection<NetworkAddress> room = rooms.openGuest(NetworkAddress.parse("192.0.2.1", ROOM_PORT))) {
                Assertions.assertEquals(RoomNetworkState.READY, rooms.getState());
                Assertions.assertTrue(room.getNetwork().getLocalAddress().isLoopback());
            }
        }
    }
}

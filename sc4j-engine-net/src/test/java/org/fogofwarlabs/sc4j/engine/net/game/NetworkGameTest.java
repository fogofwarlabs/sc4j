package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomDirectory;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.discovery.RoomSearch;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Tests the headless network game on in-memory local networks with a manual clock: a guest finds the host's published room in the host's
 * directory and joins it, both machines reach the start through their network games alone (no poll order or transport set up by the caller),
 * create the same game and run the same state hash every tick, and both leave with a complete departure; the published room is withdrawn at
 * the start.
 */
final class NetworkGameTest {
    private static final int DIGEST_LENGTH = 32;
    private static final int SCOUT_SLOT = 3;

    private static final int TICK_COUNT = 200;
    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 50_000;

    /**
     * Holds the maps of one machine in memory.
     */
    private static final class MemoryMaps implements LobbyMaps {
        private final @NotNull List<@NotNull MapReference> references;
        private final @NotNull List<byte @NotNull []> contents;

        private MemoryMaps() {
            this.references = new ArrayList<>();
            this.contents   = new ArrayList<>();
        }

        @Override
        public boolean hasMap(@NotNull MapReference map) {
            return this.readMap(map) != null;
        }

        @Override
        public byte @Nullable [] readMap(@NotNull MapReference map) {
            for (int index = 0; index < this.references.size(); index++) {
                if (this.references.get(index).isSameMap(map)) {
                    return this.contents.get(index);
                }
            }

            return null;
        }

        @Override
        public void addMap(@NotNull MapReference map, byte @NotNull [] mapContents) {
            this.references.add(map);
            this.contents.add(mapContents);
        }
    }

    /**
     * Gives the network games the scenario's game and commands.
     */
    private final class ScenarioGames implements GameSource {
        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            try {
                return NetworkGameTest.this.scenario.createGame(setup);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return NetworkGameTest.this.scenario.getCommands();
        }
    }

    /**
     * Holds the rules of the test room: the engine's defaults with the scenario's setup.
     */
    private final class ScenarioRules extends StandardRoomRules {
        @Override
        public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
            try {
                return NetworkGameTest.this.scenario.createSetup(seed);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }
    }

    private final @NotNull LockstepGameScenario scenario;

    NetworkGameTest() {
        this.scenario = new LockstepGameScenario();
    }

    @Test
    void two_machines_find_join_start_and_play_the_same_game_through_their_network_games() throws IOException {
        SessionIdentity identity = SessionIdentity.of("0.1", "duel", SemanticVersion.parse("1.0.0"),
                                                      new byte[DIGEST_LENGTH], new byte[DIGEST_LENGTH]);
        GameSetupCodec codec = new GameSetupCodec(List.of(this.scenario.getScenario().getWardens(), this.scenario.getScenario().getRaiders()),
                                                  List.of());
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        MemoryMaps hostMaps = new MemoryMaps();
        byte[] mapContents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapReference map = this.scenario.createSetup(LockstepGameScenario.SEED).getMap();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        LanNetwork guestNetwork = new LanNetwork(memory.open());

        hostMaps.addMap(map, mapContents);

        RoomState room = RoomState.create(map, List.of(RoomSlot.open(SCOUT_SLOT, 0, SCOUT_SLOT)), 2, GameOptions.DEFAULTS,
                                          SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS)));
        LobbyHost<InetSocketAddress> hostLobby = new LobbyHost<>(hostNetwork, clock, identity, codec, hostMaps, new ScenarioRules(),
                                                                 room, "host", "");
        PublishedRoom published = hostLobby.publish(new LanRoomDirectory(hostNetwork, clock, identity, List.of()), "Duel");

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(hostLobby, clock, new ScenarioGames());
             LanRoomDirectory directory = new LanRoomDirectory(guestNetwork, clock, identity, List.of(hostNetwork.getLocalAddress()))) {
            RoomSearch<InetSocketAddress> search = directory.search();

            for (int round = 0; round < ROUND_LIMIT && !search.isComplete(); round++) {
                host.poll();
                directory.poll();
                clock.advance(ROUND_MILLIS);
            }

            Assertions.assertEquals("Duel", search.getRooms().getFirst().getDescription().getRoomName());
            Assertions.assertEquals("host", search.getRooms().getFirst().getDescription().getHostName());

            RoomJoin<InetSocketAddress> join = directory.join(search.getRooms().getFirst(), "");
            LobbyGuest<InetSocketAddress> guestLobby = new LobbyGuest<>(guestNetwork, join, clock, identity, codec, new MemoryMaps(), "guest");

            try (NetworkGame<InetSocketAddress> guest = new NetworkGame<>(guestLobby, clock, new ScenarioGames())) {
                for (int round = 0; round < ROUND_LIMIT && !hostLobby.isReadyToStart(); round++) {
                    RoomMember local = guest.getLobby().getLocalMember();

                    if (local != null && local.getMapState() == LobbyMapState.PRESENT && !local.isReady()) {
                        guest.getLobby().request(RoomChange.ready(true));
                        host.getLobby().request(RoomChange.ready(true));
                    }

                    host.poll();
                    guest.poll();
                    directory.poll();
                    clock.advance(ROUND_MILLIS);
                }

                Assertions.assertTrue(hostLobby.isReadyToStart());
                Assertions.assertNull(host.getGame());

                host.start(LockstepGameScenario.SEED);

                Assertions.assertTrue(host.isStarted());
                Assertions.assertTrue(published.isWithdrawn(), "the start withdraws the published room");

                List<Long> hostHashes = new ArrayList<>();
                List<Long> guestHashes = new ArrayList<>();

                for (int round = 0; round < ROUND_LIMIT && (hostHashes.size() < TICK_COUNT || guestHashes.size() < TICK_COUNT); round++) {
                    if (hostHashes.size() < TICK_COUNT && host.runTick()) {
                        hostHashes.add(Objects.requireNonNull(host.getGame()).computeStateHash());
                    }

                    if (guestHashes.size() < TICK_COUNT && guest.isStarted() && guest.runTick()) {
                        guestHashes.add(Objects.requireNonNull(guest.getGame()).computeStateHash());
                    }

                    if (!guest.isStarted()) {
                        guest.poll();
                    }

                    clock.advance(ROUND_MILLIS);
                }

                Assertions.assertEquals(TICK_COUNT, hostHashes.size());
                Assertions.assertEquals(hostHashes, guestHashes, "the same state hash every tick");
                Assertions.assertNull(guest.getLocalPlayer(), "the guest observes");
                Assertions.assertNotNull(host.getLocalPlayer());

                host.leave();
                guest.leave();

                for (int round = 0; round < ROUND_LIMIT && !(host.isDepartureComplete() && guest.isDepartureComplete()); round++) {
                    host.poll();
                    guest.poll();
                    clock.advance(ROUND_MILLIS);
                }

                Assertions.assertTrue(host.isDepartureComplete() && guest.isDepartureComplete());
                Assertions.assertTrue(host.isFinished() && guest.isFinished());
                Assertions.assertFalse(host.runTick(), "a machine that left runs no tick");
            }
        }
    }
}

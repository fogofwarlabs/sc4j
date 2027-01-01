package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.*;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates the network games of machines that play one game of the {@link LockstepGameScenario}: the host, machine {@code 0}, plays the scout's slot
 * and the guests observe.
 */
final class NetworkGameScenario {
    private static final int SCOUT_SLOT = 3;
    private static final int SESSION_ID = 0x5C4_0001;

    /**
     * Provides the network games with the scenario's game and commands.
     */
    private final class ScenarioGames implements GameSource {
        /**
         * Creates a game of a setup in its start state, ready for its first tick. The caller closes the game ({@link Game#close()}).
         *
         * @param setup the setup
         * @return the created {@link Game} instance
         */
        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            try {
                return NetworkGameScenario.this.lockstep.createGame(setup);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        /**
         * @return the command types of the games by id
         */
        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return NetworkGameScenario.this.lockstep.getCommands();
        }
    }

    /**
     * Creates the source of one machine's start in a room of one member per address.
     *
     * @param network     the network of the machine
     * @param setup       the setup of the game
     * @param rules       the rules of the session
     * @param roomKey     the key of the room
     * @param addresses   the addresses of the machines, that of the host first
     * @param localNumber the index of the machine
     * @return the created {@link FixedStartSource} instance
     */
    static @NotNull FixedStartSource createSource(@NotNull GameNetwork<NetworkAddress> network, @NotNull GameSetup setup, @NotNull SessionRules rules,
                                                  byte @NotNull [] roomKey, @NotNull List<@NotNull NetworkAddress> addresses, int localNumber) {
        List<LockstepPeer> peers = new ArrayList<>(addresses.size());
        List<RoomMember> members = new ArrayList<>(addresses.size());
        List<PeerRoute<NetworkAddress>> routes = new ArrayList<>(addresses.size());

        for (int number = 0; number < addresses.size(); number++) {
            LockstepPeer peer = new LockstepPeer(number);

            peers.add(peer);
            members.add(new RoomMember(peer, number == 0 ? "host" : "guest " + number));
            routes.add(new PeerRoute<>(peer, addresses.get(number)));
        }

        LockstepPeer host = peers.getFirst();
        RoomState room = new RoomState(setup.getMap(), List.of(new RoomSlot(SCOUT_SLOT, SlotState.HUMAN, host, Team.of(0), SCOUT_SLOT, null)),
                                       members, addresses.size(), GameOptions.DEFAULTS, rules);

        return new FixedStartSource(network, new NetworkGameStart<>(SESSION_ID, roomKey, rules, setup, room, routes, peers.get(localNumber)));
    }


    private final @NotNull LockstepGameScenario lockstep;

    /**
     * Creates a {@link NetworkGameScenario} instance with its own {@link LockstepGameScenario}.
     */
    NetworkGameScenario() {
        this.lockstep = new LockstepGameScenario();
    }

    /**
     * @return the scenario of the games
     */
    @NotNull LockstepGameScenario getLockstep() {
        return this.lockstep;
    }


    /**
     * Creates the source of the machines' games and commands.
     *
     * @return the created {@link GameSource} instance
     */
    @NotNull GameSource createGames() {
        return new ScenarioGames();
    }

    /**
     * Creates the network games of machines on an in-memory network. The first poll of each creates its game.
     *
     * @param machineCount the number of machines
     * @param rules        the rules of the session
     * @param clock        the clock of the networks
     * @return the created {@link NetworkGame} instances in the order of the machines
     * @throws IOException if a machine's network cannot be opened
     */
    @NotNull List<@NotNull NetworkGame<NetworkAddress>> createNetworkGames(int machineCount, @NotNull SessionRules rules,
                                                                           @NotNull NetworkClock clock) throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        GameSetup setup = this.lockstep.createSetup(LockstepGameScenario.SEED);
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<LanNetwork> networks = new ArrayList<>(machineCount);
        List<NetworkAddress> addresses = new ArrayList<>(machineCount);
        List<NetworkGame<NetworkAddress>> games = new ArrayList<>(machineCount);

        for (int index = 0; index < machineCount; index++) {
            LanNetwork network = new LanNetwork(memory.open());

            networks.add(network);
            addresses.add(network.getLocalAddress());
        }

        for (int index = 0; index < machineCount; index++) {
            FixedStartSource source = createSource(networks.get(index), setup, rules, roomKey, addresses, index);

            games.add(new NetworkGame<>(new DirectWorkService().getRoot(), source, clock, this.createGames()));
        }

        return games;
    }
}

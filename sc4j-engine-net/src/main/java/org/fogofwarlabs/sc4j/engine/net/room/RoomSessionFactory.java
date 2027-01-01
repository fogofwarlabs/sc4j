package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyGuest;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Creates the rooms of one machine on any {@link GameNetwork}: a hosted room ({@link LobbyHost}), published in a room directory if one is
 * given, or a joined room ({@link LobbyGuest}), each as a {@link RoomSession} with this machine's work scope, clock, session identity, games,
 * network settings and replay format; the games create each room's factory of its network game parts
 * ({@link RoomGames#createNetworkGameFactory}). A created room owns its network; a room that cannot be created closes its network.
 */
public final class RoomSessionFactory {
    private final @NotNull WorkScope work;
    private final @NotNull NetworkClock clock;

    private final @NotNull SessionIdentity identity;
    private final @NotNull RoomGames games;

    private final @NotNull NetworkGameSettings settings;
    private final @Nullable GameFileFormat<?> format;

    /**
     * Creates a {@link RoomSessionFactory} instance of a machine.
     *
     * @param work     the parent of the game sessions' work scopes, such as the client's scope
     * @param clock    the clock of the lobbies, the transports' resends and timeouts, the link conditions and the ready stage
     * @param identity this machine's session identity, which every member of a room must share
     * @param games    the games of the rooms, with the wire form of a setup and this machine's maps
     * @param settings the settings of the games' links, transport timing and snapshot interval
     * @param format   the replay format of the started games' recordings, or {@code null} to record none
     */
    public RoomSessionFactory(@NotNull WorkScope work, @NotNull NetworkClock clock,
                              @NotNull SessionIdentity identity, @NotNull RoomGames games,
                              @NotNull NetworkGameSettings settings, @Nullable GameFileFormat<?> format) {
        this.work  = work;
        this.clock = clock;

        this.identity = identity;
        this.games    = games;

        this.settings = settings;
        this.format   = format;
    }

    /**
     * Hosts a room on a new connection of a room network and publishes it there. The host is the room's first member.
     *
     * @param <A>      the type of the network's addresses
     * @param rooms    the room network, which stays open
     * @param rules    the rules of the room
     * @param room     the room without members, on a map of this machine
     * @param hostName the host's name
     * @param password the password a guest must give, empty for a public room
     * @param roomName the room's name in the room list
     * @return the created {@link RoomSession} instance, which owns the connection
     * @throws IOException              if the connection cannot be opened or the room's map cannot be read
     * @throws IllegalArgumentException if the room has members, this machine does not have its map, or the room does not fit the room list
     * @throws IllegalStateException    if the room network is not ready or cannot publish the room
     */
    public <A> @NotNull RoomSession<A> host(@NotNull RoomNetwork<A> rooms, @NotNull RoomRules rules, @NotNull RoomState room,
                                            @NotNull String hostName, @NotNull String password, @NotNull String roomName) throws IOException {
        RoomConnection<A> connection = rooms.openHost();

        try {
            return this.host(connection.getNetwork(), rules, room, hostName, password, connection.getDirectory(), roomName);
        } catch (IOException | RuntimeException exception) {
            connection.close();

            throw exception;
        }
    }

    /**
     * Joins a room of a room network's list on a new connection.
     *
     * @param <A>      the type of the network's addresses
     * @param rooms    the room network, which stays open
     * @param found    the room, one of {@link RoomNetwork#getRooms()}
     * @param password the password of a private room, ignored for a public room
     * @param name     this member's name
     * @return the created {@link RoomSession} instance, which owns the connection
     * @throws IOException              if the connection cannot be opened
     * @throws IllegalArgumentException if the room is this machine's own
     * @throws IllegalStateException    if the room network is not ready or cannot reach the host
     */
    public <A> @NotNull RoomSession<A> join(@NotNull RoomNetwork<A> rooms, @NotNull FoundRoom<A> found, @NotNull String password,
                                            @NotNull String name) throws IOException {
        RoomConnection<A> connection = rooms.openGuest(found.getHost());

        try {
            return this.join(connection.getNetwork(), connection.getDirectory().join(found, password), name);
        } catch (RuntimeException exception) {
            connection.close();

            throw exception;
        }
    }

    /**
     * Joins a room no search found on a new connection of a room network.
     *
     * @param <A>   the type of the network's addresses
     * @param rooms the room network, which stays open
     * @param join  the join of the room, for example {@link RoomJoin#direct} at a typed address
     * @param name  this member's name
     * @return the created {@link RoomSession} instance, which owns the connection
     * @throws IOException           if the connection cannot be opened
     * @throws IllegalStateException if the room network is not ready or cannot reach the host
     */
    public <A> @NotNull RoomSession<A> join(@NotNull RoomNetwork<A> rooms, @NotNull RoomJoin<A> join, @NotNull String name) throws IOException {
        RoomConnection<A> connection = rooms.openGuest(join.getHost());

        try {
            return this.join(connection.getNetwork(), join, name);
        } catch (RuntimeException exception) {
            connection.close();

            throw exception;
        }
    }

    /**
     * Hosts a room on a network: opens the host's lobby with the room and publishes the room in a directory if one is given. The host is the
     * room's first member.
     *
     * @param <A>       the type of the network's addresses
     * @param network   the network, which the room owns and closes, also when the room cannot be hosted
     * @param rules     the rules of the room
     * @param room      the room without members, on a map of this machine
     * @param hostName  the host's name
     * @param password  the password a guest must give, empty for a public room
     * @param directory the directory to publish the room in, which the room owns once the room is published in it, or {@code null} to publish none
     * @param roomName  the room's name in the directory, ignored without a directory
     * @return the created {@link RoomSession} instance
     * @throws IOException              if the room's map cannot be read
     * @throws IllegalArgumentException if the room has members, this machine does not have its map, the rules refuse the join of the host, or the room does not fit the directory
     * @throws IllegalStateException    if the network's lobby or transfer port is open already, or the directory cannot publish the room
     */
    public <A> @NotNull RoomSession<A> host(@NotNull GameNetwork<A> network, @NotNull RoomRules rules, @NotNull RoomState room,
                                            @NotNull String hostName, @NotNull String password,
                                            @Nullable RoomDirectory<A> directory, @NotNull String roomName) throws IOException {
        LobbyHost<A> lobby;

        try {
            lobby = new LobbyHost<>(network, this.clock, this.identity, this.games.getSetupCodec(), this.games.getLobbyMaps(), rules, room,
                                    hostName, password);
        } catch (IOException | RuntimeException exception) {
            network.close();

            throw exception;
        }

        RoomSession<A> session = new RoomSession<>(this.work, lobby, this.clock, this.games, this.settings,
                                                   this.games.createNetworkGameFactory(this.settings, this.clock, this.format));

        if (directory == null) {
            return session;
        }

        try {
            lobby.publish(directory, roomName);
        } catch (RuntimeException exception) {
            session.close();

            throw exception;
        }

        return session;
    }

    /**
     * Joins a room on a network: opens a guest's lobby, which connects the room's host.
     *
     * @param <A>     the type of the network's addresses
     * @param network the network, which the room owns and closes, also when the room cannot be joined
     * @param join    the join of the room, from a room directory or {@link RoomJoin#direct} at a typed address
     * @param name    this member's name
     * @return the created {@link RoomSession} instance
     * @throws IllegalStateException if the network's lobby or transfer port is open already or the network cannot connect the host
     */
    public <A> @NotNull RoomSession<A> join(@NotNull GameNetwork<A> network, @NotNull RoomJoin<A> join, @NotNull String name) {
        LobbyGuest<A> lobby;

        try {
            lobby = new LobbyGuest<>(network, join, this.clock, this.identity, this.games.getSetupCodec(), this.games.getLobbyMaps(), name);
        } catch (RuntimeException exception) {
            network.close();

            throw exception;
        }

        return new RoomSession<>(this.work, lobby, this.clock, this.games, this.settings,
                                 this.games.createNetworkGameFactory(this.settings, this.clock, this.format));
    }
}

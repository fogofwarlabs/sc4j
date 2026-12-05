package org.fogofwarlabs.sc4j.net.discovery;

import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;

/**
 * Lists the game rooms of a network: a host publishes its room ({@link #publish}), a client searches the rooms of the run's mod
 * ({@link #search()}) and joins one ({@link #join}). The engine has one directory per network on the same types: {@link LanRoomDirectory} on
 * the discovery port of a local network, and the Beacon.Link directory ({@code beaconlink.api.LinkRoomDirectory} of the module
 * {@code sc4j-beaconlink-api}) over the nodes of an overlay. A directory owns its timing: it repeats queries, refreshes publications and
 * expires answers itself.
 * <p>
 * A directory makes the joiners of its published rooms reachable on the network, so that the host's lobby receives their greetings; a
 * guest's lobby reads the network's refusal of a join from the {@link RoomJoin}. A directory is not thread-safe: its owner polls it
 * ({@link #poll()}) on the thread that polls the network, and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public interface RoomDirectory<A> extends Closeable {
    /**
     * Starts publishing a room. A room with a password is private: its description says so, and the room's lobby refuses a joiner that does
     * not give the password.
     *
     * @param description the room's description; its privacy follows from the password
     * @param password    the password a joiner must give, empty for a public room
     * @return the published room
     * @throws IllegalArgumentException if the description does not fit the network's room listing
     * @throws IllegalStateException    if the directory cannot publish another room or is closed
     */
    @NotNull PublishedRoom publish(@NotNull RoomDescription description, @NotNull String password);

    /**
     * Starts a search for the rooms of the run's mod.
     *
     * @return the search, which the directory's polls carry out
     * @throws IllegalStateException if the directory is closed
     */
    @NotNull RoomSearch<A> search();

    /**
     * Joins a room a search found: makes its host reachable and, on a network that checks joins itself, asks the host to let this machine
     * join.
     *
     * @param room     the room
     * @param password the password of a private room, ignored for a public room
     * @return the join, which a guest's lobby greets the host with
     * @throws IllegalArgumentException if the room is this machine's own
     * @throws IllegalStateException    if this machine joins the host already or the directory is closed
     */
    @NotNull RoomJoin<A> join(@NotNull FoundRoom<A> room, @NotNull String password);

    /**
     * Carries out the due work: answers, queries, refreshes and expiries, and makes the accepted joiners of the published rooms reachable.
     *
     * @throws IOException if the network fails
     */
    void poll() throws IOException;

    /**
     * Withdraws the published rooms and ends the searches; the network stays open. Calling it again does nothing.
     */
    @Override
    void close();
}

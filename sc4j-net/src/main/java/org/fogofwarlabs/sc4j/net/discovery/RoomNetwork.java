package org.fogofwarlabs.sc4j.net.discovery;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Finds the rooms of one kind of network and opens the connections of the rooms this machine hosts or joins, for a room screen or a task: the
 * local network ({@link LanRoomNetwork}), Beacon.Link ({@code LinkRoomNetwork}) or a network of a mod. The owner updates it each frame
 * ({@link #update()}) and closes it; a room it opened goes on without it.
 * <p>
 * No method waits for the network. The room network is used by one thread.
 *
 * @param <A> the type of the network's addresses
 */
public interface RoomNetwork<A> extends Closeable {
    /**
     * @return what the network can do now
     */
    @NotNull RoomNetworkState getState();

    /**
     * Describes why the network does not reach anybody.
     *
     * @param locale the language of the text
     * @return the reason to show while the state is {@link RoomNetworkState#FAILED}, or {@link RoomNetworkState#CONNECTING} after a failed
     *         try, otherwise {@code null}
     */
    @Nullable String describeFailure(@NotNull Locale locale);

    /**
     * @return the rooms of the last complete search, the ones this machine can join first, then those of another version of the mod
     */
    @NotNull List<@NotNull FoundRoom<A>> getRooms();

    /**
     * @return {@code true} if the last complete search could ask nobody, {@code false} otherwise
     */
    boolean isSearchFailed();


    /**
     * Carries out the network's work: connects, searches and takes the rooms of a complete search. A network that fails changes its state.
     *
     * @return {@code true} if a search was completed, {@code false} otherwise
     */
    boolean update();

    /**
     * Searches again at once, or opens the network again if it failed. Does nothing while the network connects or once it is closed.
     */
    void refresh();

    /**
     * Opens the connection of a room this machine hosts.
     *
     * @return the connection, which the caller closes
     * @throws IOException           if the network cannot be opened, for example because another program uses its port
     * @throws IllegalStateException if the network is not ready
     */
    @NotNull RoomConnection<A> openHost() throws IOException;

    /**
     * Opens the connection to a room of another machine.
     *
     * @param host the address of the room's host
     * @return the connection, which the caller closes
     * @throws IOException           if the network cannot be opened
     * @throws IllegalStateException if the network is not ready
     */
    @NotNull RoomConnection<A> openGuest(@NotNull A host) throws IOException;


    /**
     * Stops the searches and closes the network, except for what an open room still uses. Calling it again does nothing.
     */
    @Override
    void close();
}

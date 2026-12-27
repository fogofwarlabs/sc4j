package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.MapCatalog;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Gives a lobby the maps of this machine by {@link MapReference} (name, size and digest): whether this machine has a map, the contents the host
 * sends to a member that misses it, and the receiver a guest receives a missing map into. The host's source and the guest's receiver are read
 * and written a chunk at a time. The engine default is {@link FolderLobbyMaps}; a mod with maps of its own, for example a {@link MapCatalog} of
 * built-in maps, adds them around it.
 * <p>
 * The same interface is the store of any other kind of file the lobby's members exchange, such as saved games ({@link MapExchange#setStore},
 * {@link LobbyFileKind}): a reference then names a file of that kind by name, size and digest. {@link FolderLobbyMaps} serves any kind of
 * file kept in folders.
 * <p>
 * The lobby calls it on the thread that polls the lobby.
 */
public interface LobbyMaps {
    /**
     * Checks whether this machine has a map.
     *
     * @param map the map reference
     * @return {@code true} if this machine has the reference's map, {@code false} otherwise
     */
    boolean hasMap(@NotNull MapReference map);

    /**
     * Opens the file contents of a map for the members that miss it ({@link MapExchange}). The lobby reads them while it offers the map and
     * closes the source when the offer ends. The contents must have the reference's size and digest; a member's download of other contents
     * fails.
     *
     * @param map the map reference
     * @return the source of the contents of the reference's map, or {@code null} if this machine cannot send it
     * @throws IOException if the map cannot be opened
     */
    @Nullable TransferSource openMap(@NotNull MapReference map) throws IOException;

    /**
     * Creates the receiver a guest receives a missing map into ({@link MapExchange}). The receiver sets how large a map it takes, holds the
     * bytes received so far, and keeps the map once its download is complete and matches the reference's size and digest.
     *
     * @param map the map reference
     * @return the created {@link MapReceiver} instance
     * @throws IOException if the receiver cannot be created
     */
    @NotNull MapReceiver createReceiver(@NotNull MapReference map) throws IOException;
}

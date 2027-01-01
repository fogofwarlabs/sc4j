package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Checks a map file a guest received before {@link FolderLobbyMaps} saves it, for example that it is a map of the game's format; a game may
 * also load the map here. A map that fails the check is not saved and stays missing.
 */
@FunctionalInterface
public interface MapFileCheck {
    /**
     * The check that takes every received file.
     */
    @NotNull MapFileCheck NONE = (map, file) -> {
    };

    /**
     * Checks a received map file.
     *
     * @param map  the map reference, whose digest the file's contents have
     * @param file the complete received file
     * @throws IOException if the file is no map of the game's format or cannot be read
     */
    void check(@NotNull MapReference map, @NotNull LocalFile file) throws IOException;
}

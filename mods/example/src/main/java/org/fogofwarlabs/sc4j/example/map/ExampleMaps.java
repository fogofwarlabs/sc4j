package org.fogofwarlabs.sc4j.example.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.MapCatalog;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapSource;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.FileMapReceiver;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.MapExchange;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSource;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;

/**
 * Holds the built-in maps of the example, files of the engine map format in the example's resources, in an engine {@link MapCatalog}: a game
 * setup names its map by {@link MapReference}, and the game definition takes them as its {@link MapSource}: every game is played on its setup's
 * map. They are the maps of a network lobby ({@link LobbyMaps}) together with the map files of the example's map folders, through the engine's
 * {@link FolderLobbyMaps}: the host sends a map's file to a member that misses it, and a member receives the map into its map folders, loads it
 * and keeps it next to the built-in ones. A map file of the folders is loaded into the maps once a lobby names it.
 * <p>
 * Crossing: 48 x 48 cells, a base with two ore fields in the north-west and the south-east corner, a ridge from the north-east to the south-west
 * corner with two crossings, annihilation victory.
 */
public final class ExampleMaps implements LobbyMaps, MapSource {
    /**
     * The resource folder of the maps.
     */
    public static final @NotNull String MAP_ROOT = "example/maps/";
    /**
     * The name of the two-player map Crossing.
     */
    public static final @NotNull String CROSSING = "Crossing";
    /**
     * The file extension of a map of the engine map format.
     */
    public static final @NotNull String MAP_FILE_EXTENSION = ".json";

    /**
     * The file names of the built-in maps in the resource folder, in menu order.
     */
    private static final @NotNull List<@NotNull String> MAP_FILES = List.of("crossing.json");

    /**
     * Loads the built-in maps from the resources of a class loader over the types of the example's content.
     *
     * @param loader  the class loader of the example's classes and resources
     * @param content the example's content, whose unit types and resource kinds the maps name
     * @param folders the example's map folders, which hold the maps received in network lobbies
     * @return the maps
     * @throws IOException if a map is missing or not a valid map of the engine format
     */
    public static @NotNull ExampleMaps load(@NotNull ClassLoader loader, @NotNull ExampleContent content, @NotNull MapFolders folders) throws IOException {
        JsonMapLoader mapLoader = new JsonMapLoader(content.getSchema());
        MapCatalog catalog = new MapCatalog();

        for (String file : MAP_FILES) {
            String resource = MAP_ROOT + file;
            byte[] contents;

            try (InputStream input = loader.getResourceAsStream(resource)) {
                if (input == null) {
                    throw Exceptions.newIOException("The example map {0} is missing.", resource);
                }

                contents = input.readAllBytes();
            }

            MapModel map = mapLoader.read(contents, resource);

            catalog.add(map.getName(), contents, map);
        }

        FolderLobbyMaps files = new FolderLobbyMaps(folders, MAP_FILE_EXTENSION, FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH, (map, file) -> {
            byte[] contents = Files.readAllBytes(file);

            catalog.add(map.getName(), contents, mapLoader.read(contents, map.getName()));
        });

        return new ExampleMaps(mapLoader, catalog, files);
    }


    private final @NotNull JsonMapLoader mapLoader;
    private final @NotNull MapCatalog catalog;
    private final @NotNull FolderLobbyMaps files;

    private ExampleMaps(@NotNull JsonMapLoader mapLoader, @NotNull MapCatalog catalog, @NotNull FolderLobbyMaps files) {
        this.mapLoader = mapLoader;
        this.catalog   = catalog;
        this.files     = files;
    }

    /**
     * @return the references of the example's maps: the built-in maps in menu order, then the maps loaded from the map folders
     */
    public @NotNull List<@NotNull MapReference> getReferences() {
        return this.catalog.getReferences();
    }


    /**
     * Checks whether this machine has a map.
     * <p>
     * A map file of the map folders with the reference's size and digest is loaded and added to the example's maps under the reference's name; a
     * file that is no map of the engine format does not count.
     *
     * @param map the map reference
     * @return {@code true} if this machine has the reference's map, {@code false} otherwise
     */
    @Override
    public boolean hasMap(@NotNull MapReference map) {
        if (this.catalog.find(map) != null) {
            return true;
        }

        try {
            byte[] contents = this.files.readMap(map);

            if (contents == null) {
                return false;
            }

            this.catalog.add(map.getName(), contents, this.mapLoader.read(contents, map.getName()));

            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    /**
     * Opens the file contents of a map for the members that miss it ({@link MapExchange}). The lobby reads them while it offers the map and closes
     * the source when the offer ends. The contents must have the reference's size and digest; a member's download of other contents fails.
     * <p>
     * A built-in map is sent from memory, any other from its file in the map folders.
     *
     * @param map the map reference
     * @return the source of the contents of the reference's map, or {@code null} if this machine cannot send it
     * @throws IOException if the map cannot be opened
     */
    @Override
    public @Nullable TransferSource openMap(@NotNull MapReference map) throws IOException {
        byte[] contents = this.catalog.findContents(map);

        return contents != null ? new ByteArrayTransferSource(contents) : this.files.openMap(map);
    }

    /**
     * Creates the receiver a guest receives a missing map into ({@link MapExchange}). The receiver sets how large a map it takes, holds the bytes
     * received so far, and keeps the map once its download is complete and matches the reference's size and digest.
     * <p>
     * The map is received into the map folders ({@link FolderLobbyMaps#createReceiver}); once complete it is loaded as a map of the engine
     * format, added to the example's maps and saved.
     *
     * @param map the map reference
     * @return the created {@link FileMapReceiver} instance
     * @throws IOException if the receiver cannot be created
     */
    @Override
    public @NotNull FileMapReceiver createReceiver(@NotNull MapReference map) throws IOException {
        return this.files.createReceiver(map);
    }

    /**
     * Returns the reference of a map of the example by its name.
     *
     * @param name the map name, such as {@link #CROSSING}
     * @return the reference
     * @throws IllegalArgumentException if no map of the example has the name
     */
    public @NotNull MapReference requireReference(@NotNull String name) {
        for (MapReference reference : this.catalog.getReferences()) {
            if (reference.getName().equals(name)) {
                return reference;
            }
        }

        throw Exceptions.newIllegalArgumentException("The example has no map named {0}.", name);
    }

    /**
     * Returns the map of a new game.
     * <p>
     * The example answers by the setup's map reference.
     *
     * @param setup the setup of the game
     * @return the map of the setup's map reference
     * @throws IllegalArgumentException if no map of the example has the setup's name and digest
     */
    @Override
    public @NotNull MapModel require(@NotNull GameSetup setup) {
        return this.catalog.require(setup);
    }

    /**
     * Returns the map of a reference.
     *
     * @param reference the reference, for example of a game setup
     * @return the map of the same name and digest
     * @throws IllegalArgumentException if no map of the example has the reference's name and digest
     */
    public @NotNull MapModel require(@NotNull MapReference reference) {
        return this.catalog.require(reference);
    }
}

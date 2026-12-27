package org.fogofwarlabs.sc4j.exampleclient;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.MapCatalog;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapSource;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.MapReceiver;
import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSource;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Holds the one built-in map of the example, a file of the engine map format in the mod's resources, in an engine {@link MapCatalog}: the game
 * definition takes it as its {@link MapSource}, and a network lobby ({@link LobbyMaps}) offers and sends it but receives no other map.
 * <p>
 * Twin Fields: 32 x 32 tiles, a base with two ore fields in the north-west and the south-east corner, two rock ridges across the middle,
 * annihilation victory.
 */
public final class ExampleMaps implements LobbyMaps, MapSource {
    /**
     * The resource path of the map.
     */
    public static final @NotNull String MAP_RESOURCE = "example-client/maps/twin-fields.json";

    /**
     * Loads the built-in map from the resources of a class loader over the types of the example's content.
     *
     * @param loader the class loader of the mod's classes and resources
     * @param schema the content schema with the pack's types registered, whose unit types and resource kinds the map names
     * @return the created {@link ExampleMaps} instance
     * @throws IOException if the map is missing or not a valid map of the engine format
     */
    public static @NotNull ExampleMaps load(@NotNull ClassLoader loader, @NotNull ContentSchema schema) throws IOException {
        MapCatalog catalog = new MapCatalog();
        byte[] contents;

        try (InputStream input = loader.getResourceAsStream(MAP_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIOException("The example map {0} is missing.", MAP_RESOURCE);
            }

            contents = input.readAllBytes();
        }

        MapModel map = new JsonMapLoader(schema).read(contents, MAP_RESOURCE);

        catalog.add(map.getName(), contents, map);

        return new ExampleMaps(catalog);
    }


    private final @NotNull MapCatalog catalog;

    private ExampleMaps(@NotNull MapCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * @return the references of the maps, the built-in map only
     */
    public @NotNull List<@NotNull MapReference> getReferences() {
        return this.catalog.getReferences();
    }


    /**
     * Returns the map of a new game.
     *
     * @param setup the setup of the game
     * @return the map of the setup's map reference
     * @throws IllegalArgumentException if the setup does not name the built-in map
     */
    @Override
    public @NotNull MapModel require(@NotNull GameSetup setup) {
        return this.catalog.require(setup);
    }

    /**
     * Returns a map by its reference.
     *
     * @param reference the map reference
     * @return the map of the same name and digest
     * @throws IllegalArgumentException if the reference does not name the built-in map
     */
    public @NotNull MapModel require(@NotNull MapReference reference) {
        return this.catalog.require(reference);
    }

    /**
     * Checks whether this machine has a map.
     *
     * @param map the map reference
     * @return {@code true} if the reference names the built-in map, {@code false} otherwise
     */
    @Override
    public boolean hasMap(@NotNull MapReference map) {
        return this.catalog.find(map) != null;
    }

    /**
     * Opens the file contents of a map for the members that miss it. The lobby reads them while it offers the map and closes the source when
     * the offer ends.
     * <p>
     * The built-in map is sent from memory.
     *
     * @param map the map reference
     * @return the source of the contents of the built-in map, or {@code null} for another map
     */
    @Override
    public @Nullable TransferSource openMap(@NotNull MapReference map) {
        byte[] contents = this.catalog.findContents(map);

        return contents != null ? new ByteArrayTransferSource(contents) : null;
    }

    /**
     * Creates the receiver a guest receives a missing map into.
     * <p>
     * The example plays its built-in map only and receives no map.
     *
     * @param map the map reference
     * @return no receiver: the method always throws
     * @throws IOException if a map is to be received: the example receives none
     */
    @Override
    public @NotNull MapReceiver createReceiver(@NotNull MapReference map) throws IOException {
        throw Exceptions.newIOException("The example plays its built-in map only and receives no map {0}.", map.getName());
    }
}

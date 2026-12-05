package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainChangeListener;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests how a game gets its map: a map source builds it from the setup's options, or a system or an initializer attaches it while the game is
 * created, and the game then has its terrain with the definition's layers and its terrain listeners and runs its later initializers and its map
 * populator with the map; a game refuses the state snapshot of a game that differs in whether it has a terrain.
 */
final class GameMapTest {
    private static final int MAP_TILES = 8;

    private static final @NotNull GameOption<MapModel> MAP_OPTION = GameOption.required("test.map", MapModel.class);
    private static final @NotNull GameOption<Boolean> WITH_MAP = GameOption.of("test.with-map", Boolean.class, false);
    private static final @NotNull TerrainLayerKey CREEP = new TerrainLayerKey("test.creep", TerrainLayerKey.Grid.TILES, 1);
    private static final @NotNull SystemKey<MapBuilder> MAP_BUILDER = SystemKey.of("map-builder", MapBuilder.class);
    private static final @NotNull SystemKey<TerrainWatcher> TERRAIN_WATCHER = SystemKey.of("terrain-watcher", TerrainWatcher.class);

    /**
     * Builds the map of its game and attaches it when it is attached; hears the terrain changes.
     */
    private static final class MapBuilder implements GameSystem, TerrainChangeListener {
        private final @NotNull List<@NotNull String> events;

        private MapBuilder(@NotNull List<@NotNull String> events) {
            this.events = events;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.attachMap(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));
        }

        @Override
        public void onTerrainChanged(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
            this.events.add("changed " + key.getName());
        }
    }

    /**
     * Hears the terrain changes of a map its game attaches later.
     */
    private static final class TerrainWatcher implements GameSystem, TerrainChangeListener {
        private final @NotNull List<@NotNull String> events;

        private TerrainWatcher(@NotNull List<@NotNull String> events) {
            this.events = events;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.events.add("attach " + (game.findMap() != null));
        }

        @Override
        public void onTerrainChanged(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
            this.events.add("changed " + key.getName());
        }
    }

    private final @NotNull List<@NotNull String> events;

    GameMapTest() {
        this.events = new ArrayList<>();
    }

    @Test
    void a_map_source_builds_the_map_from_the_setup_options() {
        MapModel map = SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES);
        GameDefinition definition = new GameDefinition.Builder().setMaps(setup -> setup.getOptions().get(MAP_OPTION)).build();
        Game game = Game.create(definition, createSetup(new GameOptions.Builder().set(MAP_OPTION, map).build()));

        Assertions.assertSame(map, game.getMap());
        Assertions.assertNotNull(game.findTerrain());
    }

    @Test
    void a_system_attaches_the_map_before_the_initializers_and_the_populator() {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(MAP_BUILDER, context -> new MapBuilder(this.events))
                .addTerrainLayer(CREEP)
                .addInitializer(game -> this.events.add("initializer " + (game.findMap() != null)))
                .setMapPopulator((game, map) -> this.events.add("populator " + (map == game.getMap())))
                .build();
        Game game = Game.create(definition, createSetup(GameOptions.DEFAULTS));

        game.getTerrain().set(CREEP, 1, 1, 1);

        Assertions.assertEquals(List.of("initializer true", "populator true", "changed test.creep"), this.events);
        Assertions.assertEquals(1, game.getTerrain().get(CREEP, 1, 1));
        Assertions.assertThrows(IllegalStateException.class, () -> game.attachMap(game.getMap()));
    }

    @Test
    void an_initializer_attaches_the_map_it_built_before_the_later_initializers_and_the_populator() {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(TERRAIN_WATCHER, context -> new TerrainWatcher(this.events))
                .addTerrainLayer(CREEP)
                .addInitializer(game -> {
                    this.events.add("world " + (game.findMap() != null));
                    game.attachMap(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));
                })
                .addInitializer(game -> this.events.add("initializer " + (game.findTerrain() != null)))
                .setMapPopulator((game, map) -> this.events.add("populator " + (map == game.getMap())))
                .build();
        Game game = Game.create(definition, createSetup(GameOptions.DEFAULTS));

        game.getTerrain().set(CREEP, 1, 1, 1);

        Assertions.assertEquals(List.of("attach false", "world false", "initializer true", "populator true", "changed test.creep"), this.events);
        Assertions.assertEquals(1, game.getTerrain().get(CREEP, 1, 1));
        Assertions.assertThrows(IllegalStateException.class, () -> game.attachMap(game.getMap()));
    }

    @Test
    void a_game_refuses_the_snapshot_of_a_game_that_differs_in_whether_it_has_a_terrain() {
        GameDefinition definition = new GameDefinition.Builder()
                .addInitializer(game -> {
                    if (game.getSetup().getOptions().get(WITH_MAP)) {
                        game.attachMap(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));
                    }
                })
                .build();
        Game mapped = Game.create(definition, createSetup(new GameOptions.Builder().set(WITH_MAP, true).build()));
        Game unmapped = Game.create(definition, createSetup(GameOptions.DEFAULTS));
        StateSnapshot mappedSnapshot = StateSnapshot.capture(mapped);
        StateSnapshot unmappedSnapshot = StateSnapshot.capture(unmapped);

        IOException held = Assertions.assertThrows(IOException.class, () -> mappedSnapshot.restore(unmapped));
        IOException lacked = Assertions.assertThrows(IOException.class, () -> unmappedSnapshot.restore(mapped));

        Assertions.assertNotNull(mapped.findTerrain());
        Assertions.assertNull(unmapped.findTerrain());
        Assertions.assertEquals("The state snapshot holds the terrain, which the game does not have.", held.getMessage());
        Assertions.assertEquals("The game has the terrain, which the state snapshot does not hold.", lacked.getMessage());
    }

    private static @NotNull GameSetup createSetup(@NotNull GameOptions options) {
        return new GameSetup.Builder(new MapReference("built", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                            .setOptions(options)
                                                                            .build();
    }
}

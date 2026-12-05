package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Tests the terrain of a running game: the map's terrain is sealed, a game changes its own copy (engine and game layers, single cells and bulk),
 * which the state hash covers, a state snapshot restores and the listeners hear, another game of the same map keeps the map's terrain, and heavy
 * changes under rollback give the hashes of a straight run; a layer in the game's storage follows the game's own writes, which the game reports,
 * and keeps the hash, snapshot and listener contracts, or leaves its hash and snapshot to the game's own state; the passability keys are the
 * same on every map, and the passability and the elevations read through the game's storage.
 */
final class GameTerrainTest {
    private static final @NotNull MovementLayer NAVAL = new MovementLayer(ContentId.of("test", "naval"));
    private static final @NotNull TerrainLayerKey CREEP = new TerrainLayerKey("test.creep", TerrainLayerKey.Grid.TILES, 1);
    private static final @NotNull TerrainLayerKey MARKS = new TerrainLayerKey("test.marks", TerrainLayerKey.Grid.TILES, 3);

    private static final int CREEP_TILE = 41;
    private static final int MARK = 2;

    private static final int STEP_COUNT = 60;
    private static final int SNAPSHOT_INTERVAL = 7;
    private static final int MISPREDICTED_STEPS = 4;

    /**
     * Holds the cells of a layer in an array, as game memory that the game's own code writes.
     */
    private static final class MemoryStorage implements TerrainStorage {
        private final @NotNull GridTopology grid;
        private final boolean gameState;

        private final int @NotNull [] cells;

        private MemoryStorage(@NotNull GridTopology grid, boolean gameState) {
            this.grid      = grid;
            this.gameState = gameState;

            this.cells = new int[grid.getColumnCount() * grid.getRowCount()];
        }

        @Override
        public int read(int cell) {
            return this.cells[cell];
        }

        @Override
        public void write(int cell, int value) {
            this.cells[cell] = value;
        }

        @Override
        public boolean isGameState() {
            return this.gameState;
        }

        /**
         * Writes a cell as the game's own code does, past the terrain.
         */
        private void writeDirectly(int column, int row, int value) {
            this.cells[row * this.grid.getColumnCount() + column] = value;
        }
    }

    /**
     * Creates a storage of a layer that holds a copy of a map's layer.
     */
    private static @NotNull MemoryStorage copyLayer(@NotNull GridTopology grid, @NotNull TerrainLayer layer) {
        MemoryStorage storage = new MemoryStorage(grid, false);

        for (int row = 0; row < grid.getRowCount(); row++) {
            for (int column = 0; column < grid.getColumnCount(); column++) {
                storage.writeDirectly(column, row, layer.get(column, row));
            }
        }

        return storage;
    }

    /**
     * Changes much of the terrain in one step: a band of the tiles, a creep rectangle, single elevations and every buildable tile of a column,
     * shifted by the step and the variant.
     */
    private static void changeTerrain(@NotNull GameTerrain terrain, int step, int variant) {
        int columnCount = terrain.getTileGrid().getColumnCount();
        int rowCount = terrain.getTileGrid().getRowCount();
        int row = (step * 3 + variant) % rowCount;

        terrain.fill(TerrainLayerKey.TILE, 0, row, columnCount, 1, (step * 31 + variant) % TerrainLayerKey.LARGEST_MAXIMUM_VALUE);
        terrain.fill(CREEP, step % columnCount, 0, 1, rowCount, (step + variant) % 2);
        terrain.setElevation(step % terrain.getWalkGrid().getColumnCount(), (step * 7) % terrain.getWalkGrid().getRowCount(), (step + variant) % 3);

        if (step % 5 == 0) {
            terrain.fillLayer(TerrainLayerKey.TILE, variant);
        }
    }


    private final @NotNull SkirmishScenario scenario;

    GameTerrainTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void a_built_map_seals_its_terrain() throws IOException {
        Game game = this.createGames(1)[0];
        TerrainGrid mapTerrain = game.getMap().getTerrain();

        Assertions.assertTrue(mapTerrain.isSealed());
        Assertions.assertThrows(IllegalStateException.class, () -> mapTerrain.setBuildable(0, 0, true));
        Assertions.assertThrows(IllegalStateException.class, () -> mapTerrain.getBuildability().set(0, 0, 1));
        Assertions.assertThrows(IllegalStateException.class, () -> game.getTerrain().getBuildability().set(0, 0, 1));
    }

    @Test
    void a_game_changes_its_own_terrain_only() throws IOException {
        Game[] games = this.createGames(2);
        GameTerrain terrain = games[0].getTerrain();
        boolean buildable = terrain.isBuildable(1, 1);
        boolean passable = terrain.isPassable(MovementLayer.GROUND, 2, 2);
        long hash = games[0].computeStateHash();
        int changeCount = terrain.getChangeCount();

        terrain.setBuildable(1, 1, !buildable);
        terrain.setPassable(MovementLayer.GROUND, 2, 2, !passable);

        Assertions.assertEquals(!buildable, terrain.isBuildable(1, 1));
        Assertions.assertEquals(!passable, terrain.isPassable(MovementLayer.GROUND, 2, 2));
        Assertions.assertEquals(buildable, games[0].getMap().getTerrain().isBuildable(1, 1), "the map keeps its terrain");
        Assertions.assertEquals(buildable, games[1].getTerrain().isBuildable(1, 1), "another game of the map keeps the map's terrain");
        Assertions.assertNotEquals(hash, games[0].computeStateHash());
        Assertions.assertEquals(changeCount + 2, terrain.getChangeCount());
        Assertions.assertThrows(IllegalArgumentException.class, () -> terrain.setPassable(NAVAL, 0, 0, true));
    }

    @Test
    void a_snapshot_restores_the_changed_cells() throws IOException {
        Game game = this.createGames(1)[0];
        GameTerrain terrain = game.getTerrain();
        boolean buildable = terrain.isBuildable(1, 1);

        terrain.setElevation(3, 3, 2);

        StateSnapshot snapshot = StateSnapshot.capture(game);
        int changeCount = terrain.getChangeCount();

        terrain.setElevation(3, 3, 0);
        terrain.setBuildable(1, 1, !buildable);
        snapshot.restore(game);

        Assertions.assertEquals(2, terrain.getElevation(3, 3));
        Assertions.assertEquals(buildable, terrain.isBuildable(1, 1));
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());
        Assertions.assertTrue(terrain.getChangeCount() > changeCount, "a restore counts as a change for the caches");
    }

    @Test
    void a_game_layer_and_the_tiles_change_in_bulk_and_are_heard() throws IOException {
        Game game = this.createGames(1)[0];
        GameTerrain terrain = game.getTerrain();
        List<String> changes = new ArrayList<>();
        long hash = game.computeStateHash();
        int mapTile = terrain.get(TerrainLayerKey.TILE, 0, 3);

        terrain.addListener((key, firstColumn, firstRow, lastColumn, lastRow) -> changes.add(key + " " + firstColumn + "," + firstRow + "-" +
                                                                                             lastColumn + "," + lastRow));

        StateSnapshot snapshot = StateSnapshot.capture(game);

        terrain.fill(CREEP, 1, 2, 3, 2, 1);
        terrain.setCells(TerrainLayerKey.TILE, new int[]{4, 0}, new int[]{1, 3}, 2, CREEP_TILE);

        Assertions.assertEquals(1, terrain.get(CREEP, 3, 3));
        Assertions.assertEquals(0, terrain.get(CREEP, 4, 3));
        Assertions.assertEquals(CREEP_TILE, terrain.get(TerrainLayerKey.TILE, 0, 3));
        Assertions.assertEquals(List.of("test.creep 1,2-3,3", "sc4j.tile 0,1-4,3"), changes);
        Assertions.assertNotEquals(hash, game.computeStateHash());
        Assertions.assertThrows(IllegalArgumentException.class, () -> terrain.fill(CREEP, 0, 0, 1, 1, 2));

        snapshot.restore(game);

        Assertions.assertEquals(0, terrain.get(CREEP, 3, 3));
        Assertions.assertEquals(mapTile, terrain.get(TerrainLayerKey.TILE, 0, 3), "the tile code of the map");
        Assertions.assertEquals(hash, game.computeStateHash());
        Assertions.assertEquals(4, changes.size(), "a restore is heard once per layer it changed");
    }

    @Test
    void heavy_terrain_changes_under_rollback_hash_like_a_straight_run() throws IOException {
        Game[] games = this.createGames(2);
        long[] straightHashes = new long[STEP_COUNT];

        for (int step = 0; step < STEP_COUNT; step++) {
            changeTerrain(games[0].getTerrain(), step, 0);

            straightHashes[step] = games[0].computeStateHash();
        }

        Game game = games[1];
        StateSnapshot snapshot = StateSnapshot.capture(game);
        int snapshotStep = 0;

        for (int step = 0; step < STEP_COUNT; step++) {
            if (step % SNAPSHOT_INTERVAL == 0 && step > 0) {
                for (int mispredicted = 0; mispredicted < MISPREDICTED_STEPS; mispredicted++) {
                    changeTerrain(game.getTerrain(), step + mispredicted, 1);
                    game.computeStateHash();
                }

                snapshot.restore(game);

                for (int replayed = snapshotStep; replayed < step; replayed++) {
                    changeTerrain(game.getTerrain(), replayed, 0);

                    Assertions.assertEquals(straightHashes[replayed], game.computeStateHash(), "replayed step " + replayed);
                }

                snapshot     = StateSnapshot.capture(game);
                snapshotStep = step;
            }

            changeTerrain(game.getTerrain(), step, 0);

            Assertions.assertEquals(straightHashes[step], game.computeStateHash(), "step " + step);
        }
    }

    @Test
    void a_layer_in_the_game_storage_follows_the_game_writes_and_hashes_like_a_layer_of_the_terrain() throws IOException {
        List<MemoryStorage> storages = new ArrayList<>();
        Game held = this.createGames(1)[0];
        TerrainLayer mapBuildability = held.getMap().getTerrain().getBuildability();
        Game stored = this.createGames(1, builder -> builder.setTerrainStorage(TerrainLayerKey.BUILDABILITY, (context, grid) -> {
            MemoryStorage storage = new MemoryStorage(grid, false);

            for (int row = 0; row < grid.getRowCount(); row++) {
                for (int column = 0; column < grid.getColumnCount(); column++) {
                    storage.writeDirectly(column, row, mapBuildability.get(column, row));
                }
            }

            storages.add(storage);

            return storage;
        }))[0];
        GameTerrain terrain = stored.getTerrain();
        MemoryStorage memory = storages.getFirst();
        List<String> changes = new ArrayList<>();
        boolean buildable = terrain.isBuildable(1, 1);

        terrain.addListener((key, firstColumn, firstRow, lastColumn, lastRow) -> changes.add(key + " " + firstColumn + "," + firstRow + "-" +
                                                                                             lastColumn + "," + lastRow));

        Assertions.assertTrue(terrain.isInGameStorage(TerrainLayerKey.BUILDABILITY));
        Assertions.assertFalse(terrain.isInGameStorage(TerrainLayerKey.ELEVATION));
        Assertions.assertEquals(held.computeStateHash(), stored.computeStateHash(), "a storage that holds the map's values lists nothing");

        memory.writeDirectly(1, 1, buildable ? 0 : 1);

        Assertions.assertEquals(!buildable, terrain.isBuildable(1, 1), "the layer reads the game's own write");

        terrain.reportChange(TerrainLayerKey.BUILDABILITY, 1, 1, 1, 1);
        held.getTerrain().setBuildable(1, 1, !buildable);

        Assertions.assertEquals(held.computeStateHash(), stored.computeStateHash(), "a reported write hashes like a change of the terrain");
        Assertions.assertEquals(List.of("sc4j.buildability 1,1-1,1"), changes);

        StateSnapshot snapshot = StateSnapshot.capture(stored);
        boolean otherBuildable = terrain.isBuildable(2, 2);

        terrain.setBuildable(2, 2, !otherBuildable);

        Assertions.assertEquals(otherBuildable ? 0 : 1, memory.read(2 * terrain.getTileGrid().getColumnCount() + 2),
                                "the terrain writes the storage");

        memory.writeDirectly(1, 1, buildable ? 1 : 0);
        terrain.reportChange(TerrainLayerKey.BUILDABILITY, 1, 1, 1, 1);
        snapshot.restore(stored);

        Assertions.assertEquals(!buildable, terrain.isBuildable(1, 1), "a restore writes the storage back");
        Assertions.assertEquals(otherBuildable, terrain.isBuildable(2, 2));
        Assertions.assertEquals(snapshot.getStateHash(), stored.computeStateHash());
        Assertions.assertThrows(IllegalArgumentException.class, () -> terrain.reportChange(TerrainLayerKey.ELEVATION, 0, 0, 0, 0),
                                "a layer of the terrain changes through the terrain");
        Assertions.assertThrows(IndexOutOfBoundsException.class,
                                () -> terrain.reportChange(TerrainLayerKey.BUILDABILITY, 0, 0, 0, Integer.MAX_VALUE));
    }

    @Test
    void a_layer_in_a_storage_of_the_game_state_is_heard_but_left_out_of_the_hash_and_the_snapshot() throws IOException {
        List<MemoryStorage> storages = new ArrayList<>();
        Game game = this.createGames(1, builder -> builder.setTerrainStorage(MARKS, (context, grid) -> {
            MemoryStorage storage = new MemoryStorage(grid, true);

            storage.writeDirectly(0, 0, MARK);
            storages.add(storage);

            return storage;
        }))[0];
        GameTerrain terrain = game.getTerrain();
        MemoryStorage memory = storages.getFirst();
        List<TerrainLayerKey> changes = new ArrayList<>();
        long hash = game.computeStateHash();
        int changeCount = terrain.getChangeCount();

        terrain.addListener((key, firstColumn, firstRow, lastColumn, lastRow) -> changes.add(key));

        Assertions.assertEquals(MARK, terrain.get(MARKS, 0, 0));

        StateSnapshot snapshot = StateSnapshot.capture(game);

        memory.writeDirectly(3, 2, 1);
        terrain.reportChange(MARKS, 3, 2, 3, 2);
        terrain.fill(MARKS, 0, 0, 2, 1, 1);

        Assertions.assertEquals(hash, game.computeStateHash(), "the game hashes its own state");
        Assertions.assertEquals(List.of(MARKS, MARKS), changes);
        Assertions.assertEquals(changeCount + 2, terrain.getChangeCount());

        snapshot.restore(game);

        Assertions.assertEquals(1, terrain.get(MARKS, 3, 2), "the game restores its own state");
        Assertions.assertEquals(1, terrain.get(MARKS, 0, 0));
    }

    @Test
    void the_passability_and_the_elevations_read_through_the_game_storage_under_keys_every_map_shares() throws IOException {
        List<MemoryStorage> storages = new ArrayList<>();
        TerrainLayerKey ground = TerrainLayerKey.ofPassability(MovementLayer.GROUND);
        Game held = this.createGames(1)[0];
        TerrainGrid mapTerrain = held.getMap().getTerrain();
        TerrainLayer mapGround = mapTerrain.findPassability(MovementLayer.GROUND);

        Assertions.assertNotNull(mapGround);

        Game stored = this.createGames(1, builder -> builder.setTerrainStorage(ground, (context, grid) -> {
            MemoryStorage storage = copyLayer(grid, mapGround);

            storages.add(storage);

            return storage;
        }).setTerrainStorage(TerrainLayerKey.ELEVATION, (context, grid) -> {
            MemoryStorage storage = copyLayer(grid, mapTerrain.getElevations());

            storages.add(storage);

            return storage;
        }))[0];
        GameTerrain terrain = stored.getTerrain();
        boolean passable = terrain.isPassable(MovementLayer.GROUND, 1, 1);

        Assertions.assertSame(ground, mapTerrain.findPassabilityKey(MovementLayer.GROUND));
        Assertions.assertSame(ground, stored.getMap().getTerrain().findPassabilityKey(MovementLayer.GROUND), "another map has the same key");
        Assertions.assertSame(ground, TerrainLayerKey.ofPassability(new MovementLayer(MovementLayer.GROUND.getId())));
        Assertions.assertNotSame(ground, TerrainLayerKey.ofPassability(NAVAL));
        Assertions.assertTrue(terrain.isInGameStorage(ground));
        Assertions.assertTrue(terrain.isInGameStorage(TerrainLayerKey.ELEVATION));
        Assertions.assertEquals(held.computeStateHash(), stored.computeStateHash(), "a storage that holds the map's values lists nothing");

        storages.getFirst().writeDirectly(1, 1, passable ? 0 : 1);
        storages.getLast().writeDirectly(1, 1, MARK);

        Assertions.assertEquals(!passable, terrain.isPassable(MovementLayer.GROUND, 1, 1), "the passability reads the game's own write");
        Assertions.assertEquals(!passable, terrain.findPassability(MovementLayer.GROUND).isSet(1, 1));
        Assertions.assertEquals(MARK, terrain.getElevation(1, 1), "the elevations read the game's own write");
    }

    private @NotNull Game @NotNull [] createGames(int count) throws IOException {
        return this.createGames(count, builder -> builder);
    }

    private @NotNull Game @NotNull [] createGames(int count, @NotNull UnaryOperator<GameDefinition.Builder> layers) throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameDefinition definition = layers.apply(this.scenario.createDefinition(map).addTerrainLayer(CREEP)).build();
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .build();
        Game[] games = new Game[count];

        for (int index = 0; index < count; index++) {
            games[index] = Game.create(definition, setup);
        }

        return games;
    }
}

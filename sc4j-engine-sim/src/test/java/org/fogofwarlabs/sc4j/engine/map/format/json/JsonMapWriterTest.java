package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.map.*;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend;
import org.fogofwarlabs.sc4j.engine.terrain.StandardBoundaryTileSelector;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.trigger.Trigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerVariable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Tests that {@link JsonMapWriter} writes maps that {@link JsonMapLoader} reads back into equal maps, with mod sections, and names what the
 * format cannot hold.
 */
final class JsonMapWriterTest {
    private static final @NotNull String ISOMETRIC_MAP = """
                                                         {"format": "sc4j-map", "version": 1, "name": "atoll", "tileset": "sea",
                                                          "grid": {"shape": "isometric", "cellWidth": 64, "cellHeight": 32, "columns": 3, "rows": 2,
                                                                   "walkDivisions": 2},
                                                          "neutralSlot": 2,
                                                          "terrain": {"legend": {".": {"passable": ["sc4j:ground"], "buildable": true},
                                                                                 "~": {"passable": ["test:naval"], "elevation": 0},
                                                                                 "#": {"elevation": 3}},
                                                                      "rows": [".~#", "~~."]},
                                                          "startLocations": [{"slot": 0, "x": 96, "y": 32}],
                                                          "resources": [{"type": "test:gold-mine", "kind": "test:gold", "amount": 500, "x": 32, "y": 32}],
                                                          "units": [{"type": "test:scout", "slot": 1, "x": 96, "y": 40}],
                                                          "locations": [{"name": "shore", "left": 0, "top": 0, "right": 63, "bottom": 31}],
                                                          "variables": [{"name": "wave"}, {"name": "kills", "scope": "player", "value": 2}],
                                                          "victory": "elimination",
                                                          "markers": ["harbor", "lighthouse"],
                                                          "rocks": [{"column": 0, "row": 0}],
                                                          "triggers": [{"players": [0, 1], "repeating": true,
                                                                        "conditions": [{"type": "always"}, {"type": "never"},
                                                                                       {"type": "elapsed-ticks", "comparison": "at-most", "amount": 5},
                                                                                       {"type": "unit-count", "player": 1, "unitType": "test:scout",
                                                                                        "location": "shore", "comparison": "exactly", "amount": 2},
                                                                                       {"type": "opponents-defeated", "player": 0},
                                                                                       {"type": "timer", "timer": 1, "comparison": "at-least", "amount": 9},
                                                                                       {"type": "resource-amount", "resourceKind": "test:gold",
                                                                                        "amount": 100},
                                                                                       {"type": "variable", "variable": "wave", "amount": 3},
                                                                                       {"type": "variable", "variable": "kills", "player": "allies",
                                                                                        "comparison": "at-most", "amount": 7}],
                                                                        "actions": [{"type": "victory"}, {"type": "defeat", "player": 1}, {"type": "draw"},
                                                                                    {"type": "display-message", "text": "Land ho"},
                                                                                    {"type": "set-timer", "timer": 1, "amount": 30},
                                                                                    {"type": "set-timer", "timer": 1, "operation": "add", "amount": 5},
                                                                                    {"type": "pause-timer", "timer": 1},
                                                                                    {"type": "resume-timer", "timer": 1},
                                                                                    {"type": "set-resource", "player": "all", "resourceKind": "test:gold",
                                                                                     "operation": "subtract", "amount": 10},
                                                                                    {"type": "set-variable", "variable": "wave", "operation": "add",
                                                                                     "amount": 1},
                                                                                    {"type": "set-variable", "variable": "kills",
                                                                                     "player": {"type": "team", "team": 1}},
                                                                                    {"type": "wait", "amount": 4}, {"type": "repeat-trigger"},
                                                                                    {"type": "create-units", "unitType": "test:scout", "location": "shore"},
                                                                                    {"type": "remove-units", "unitTag": "sc4j:structure"},
                                                                                    {"type": "kill-units", "player": "enemies", "amount": 2},
                                                                                    {"type": "order-units", "player": "neutral", "order": "test:march",
                                                                                     "destination": "shore"},
                                                                                    {"type": "order-units", "order": "test:march", "amount": 1},
                                                                                    {"type": "give-units", "player": 2, "targetPlayer": 0, "amount": 1},
                                                                                    {"type": "move-location", "destination": "shore", "unitType": "test:scout"},
                                                                                    {"type": "set-relation", "otherPlayer": 1, "relation": "enemy"}]}]}
                                                         """;

    /**
     * The trigger of {@link #ISOMETRIC_MAP} as the writer writes it, every field of every condition and action.
     */
    private static final @NotNull String WRITTEN_TRIGGER = """
                                                           {"players": [0, 1], "repeating": true,
                                                            "conditions": [{"type": "always"}, {"type": "never"},
                                                                           {"type": "elapsed-ticks", "comparison": "at-most", "amount": 5},
                                                                           {"type": "unit-count", "player": 1, "unitType": "test:scout",
                                                                            "location": "shore", "comparison": "exactly", "amount": 2},
                                                                           {"type": "opponents-defeated", "player": 0},
                                                                           {"type": "timer", "timer": 1, "comparison": "at-least", "amount": 9},
                                                                           {"type": "resource-amount", "player": "current",
                                                                            "resourceKind": "test:gold", "comparison": "at-least", "amount": 100},
                                                                           {"type": "variable", "variable": "wave", "comparison": "at-least",
                                                                            "amount": 3},
                                                                           {"type": "variable", "variable": "kills", "player": "allies",
                                                                            "comparison": "at-most", "amount": 7}],
                                                            "actions": [{"type": "victory", "player": "current"}, {"type": "defeat", "player": 1},
                                                                        {"type": "draw", "player": "current"},
                                                                        {"type": "display-message", "player": "current", "text": "Land ho"},
                                                                        {"type": "set-timer", "timer": 1, "operation": "set", "amount": 30},
                                                                        {"type": "set-timer", "timer": 1, "operation": "add", "amount": 5},
                                                                        {"type": "pause-timer", "timer": 1}, {"type": "resume-timer", "timer": 1},
                                                                        {"type": "set-resource", "player": "all", "resourceKind": "test:gold",
                                                                         "operation": "subtract", "amount": 10},
                                                                        {"type": "set-variable", "variable": "wave", "operation": "add",
                                                                         "amount": 1},
                                                                        {"type": "set-variable", "variable": "kills",
                                                                         "player": {"type": "team", "team": 1}, "operation": "set", "amount": 0},
                                                                        {"type": "wait", "amount": 4}, {"type": "repeat-trigger"},
                                                                        {"type": "create-units", "player": "current", "unitType": "test:scout",
                                                                         "location": "shore", "amount": 1},
                                                                        {"type": "remove-units", "player": "current", "unitTag": "sc4j:structure",
                                                                         "amount": -1},
                                                                        {"type": "kill-units", "player": "enemies", "amount": 2},
                                                                        {"type": "order-units", "player": "neutral", "order": "test:march",
                                                                         "destination": "shore", "amount": -1},
                                                                        {"type": "order-units", "player": "current", "order": "test:march",
                                                                         "amount": 1},
                                                                        {"type": "give-units", "player": 2, "targetPlayer": 0, "amount": 1},
                                                                        {"type": "move-location", "destination": "shore", "player": "current",
                                                                         "unitType": "test:scout"},
                                                                        {"type": "set-relation", "player": "current", "otherPlayer": 1,
                                                                         "relation": "enemy"}]}
                                                           """;

    private static final int SQUARE_CELL_SIZE = 32;
    private static final int ISOMETRIC_CELL_WIDTH = 64;
    private static final int ISOMETRIC_WALK_DIVISIONS = 2;

    private static final int TILED_COLUMNS = 12;
    private static final int TILED_ROWS = 8;
    /**
     * The tile of water alone, followed by its boundary tiles over lowland by case.
     */
    private static final int WATER_TILE = 100;
    private static final int WATER_TILE_COUNT = 15;
    /**
     * The boundary case of a cell with water on its second and third corner, the right side of a square cell.
     */
    private static final int SECOND_AND_THIRD_CORNER_CASE = 0b0110;

    /**
     * The data of the test's mod section: named markers of the map.
     */
    private static final class Markers {
        private static final @NotNull DataKey<Markers> KEY = DataKey.of("test:markers", Markers.class);

        private final @NotNull List<@NotNull String> names;

        private Markers(@NotNull List<@NotNull String> names) {
            this.names = List.copyOf(names);
        }

        private @NotNull List<@NotNull String> getNames() {
            return this.names;
        }
    }

    /**
     * The data of the test's section that changes the terrain: rocks, each a tile that units do not pass and buildings do not take.
     */
    private static final class Rocks {
        private static final @NotNull DataKey<Rocks> KEY = DataKey.of("test:rocks", Rocks.class);

        private final @NotNull List<?> cells;

        private Rocks(@NotNull List<?> cells) {
            this.cells = List.copyOf(cells);
        }

        private @NotNull List<?> getCells() {
            return this.cells;
        }
    }

    private static final @NotNull JsonMapSections SECTIONS = new JsonMapSections.Builder().addSection("markers", JsonMapWriterTest::readMarkers,
                                                                                                      JsonMapWriterTest::writeMarkers)
                                                                                          .addSection("rocks", JsonMapWriterTest::readRocks,
                                                                                                      JsonMapWriterTest::writeRocks)
                                                                                          .build();

    private static void readMarkers(@NotNull Object value, @NotNull String location, @NotNull TerrainGrid terrain, MapModel.@NotNull Builder map,
                                    @NotNull PropertyReadContext types) throws IOException {
        List<String> names = new ArrayList<>();
        List<?> elements = JsonObjectReader.toArray(value, location);

        for (int index = 0; index < elements.size(); index++) {
            names.add(JsonObjectReader.toText(elements.get(index), JsonObjectReader.getElementLocation(location, index)));
        }

        map.set(Markers.KEY, new Markers(names));
    }

    private static @Nullable Object writeMarkers(@NotNull MapModel map) {
        Markers markers = map.find(Markers.KEY);

        return markers != null ? markers.getNames() : null;
    }

    /**
     * Reads the rocks and takes the passability and buildability of their tiles.
     */
    private static void readRocks(@NotNull Object value, @NotNull String location, @NotNull TerrainGrid terrain, MapModel.@NotNull Builder map,
                                  @NotNull PropertyReadContext types) throws IOException {
        List<?> rocks = JsonObjectReader.toArray(value, location);
        int walkDivisions = terrain.getWalkGrid().getColumnCount() / terrain.getTileGrid().getColumnCount();

        for (int index = 0; index < rocks.size(); index++) {
            JsonObjectReader rock = JsonObjectReader.of(rocks.get(index), JsonObjectReader.getElementLocation(location, index));
            int column = rock.getInt("column");
            int row = rock.getInt("row");

            terrain.setBuildable(column, row, false);

            for (int walkRow = row * walkDivisions; walkRow < (row + 1) * walkDivisions; walkRow++) {
                for (int walkColumn = column * walkDivisions; walkColumn < (column + 1) * walkDivisions; walkColumn++) {
                    terrain.setPassable(MovementLayer.GROUND, walkColumn, walkRow, false);
                }
            }
        }

        map.set(Rocks.KEY, new Rocks(rocks));
    }

    private static @Nullable Object writeRocks(@NotNull MapModel map) {
        Rocks rocks = map.find(Rocks.KEY);

        return rocks != null ? rocks.getCells() : null;
    }

    private static void ignoreSection(@NotNull Object value, @NotNull String location, @NotNull TerrainGrid terrain, MapModel.@NotNull Builder map,
                                      @NotNull PropertyReadContext types) {
    }


    private final @NotNull ContentRegistry content;

    private final @NotNull JsonMapLoader loader;
    private final @NotNull JsonMapWriter writer;

    JsonMapWriterTest() {
        this.content = new ContentRegistry();

        this.content.register(new UnitType(ContentId.of("test", "gold-mine")));
        this.content.register(new UnitType(ContentId.of("test", "scout")));
        this.content.register(new ResourceKind(ContentId.of("test", "gold")));
        this.content.register(new MovementLayer(ContentId.of("test", "naval")));
        this.content.register(new OrderType(ContentId.of("test", "march")));

        this.loader = new JsonMapLoader(this.content, JsonTriggerTypes.STANDARD, SECTIONS);
        this.writer = new JsonMapWriter(JsonTriggerTypes.STANDARD, SECTIONS);
    }

    @Test
    void write_should_give_a_file_that_reads_back_into_an_equal_map() throws IOException {
        MapModel original = this.loader.read(MapTestResources.read(MapTestResources.TWIN_ROCKS), MapTestResources.TWIN_ROCKS);
        byte[] written = this.writer.write(original);
        MapModel reread = this.loader.read(written, "written.json");

        assertEqualMaps(original, reread);
        Assertions.assertArrayEquals(written, this.writer.write(reread));
    }

    @Test
    void write_should_keep_an_isometric_map_with_every_standard_trigger_type_and_a_mod_section(@TempDir @NotNull Path folder) throws IOException {
        MapModel original = this.loader.read(ISOMETRIC_MAP.getBytes(StandardCharsets.UTF_8), "atoll.json");
        Path file = folder.resolve("atoll.json");

        this.writer.write(original, LocalFile.of(file));

        MapModel reread = this.loader.load(LocalFile.of(file));

        assertEqualMaps(original, reread);
        Assertions.assertEquals(List.of("harbor", "lighthouse"), reread.get(Markers.KEY).getNames());
        Assertions.assertEquals(3, reread.get(StandardMapData.KEY).getTriggers().size());
        Assertions.assertEquals(JsonReader.parse(WRITTEN_TRIGGER.getBytes(StandardCharsets.UTF_8)),
                                JsonObjectReader.parse(Files.readAllBytes(file), file.toString()).getArray("triggers").getLast());
        Assertions.assertArrayEquals(this.writer.write(original), this.writer.write(reread));
    }

    @Test
    void write_should_write_the_legend_under_a_section_that_changes_the_terrain() throws IOException {
        MapModel original = this.loader.read(ISOMETRIC_MAP.getBytes(StandardCharsets.UTF_8), "atoll.json");
        MapModel reread = this.loader.read(this.writer.write(original), "written.json");
        TerrainGrid terrain = reread.getTerrain();

        assertEqualMaps(original, reread);
        Assertions.assertEquals(original.get(StandardMapData.KEY).getLegend(), reread.get(StandardMapData.KEY).getLegend());
        Assertions.assertFalse(terrain.isBuildable(0, 0));
        Assertions.assertFalse(terrain.isPassable(MovementLayer.GROUND, 0, 0));
        Assertions.assertTrue(terrain.isBuildable(2, 1));
        Assertions.assertTrue(terrain.isPassable(MovementLayer.GROUND, 2 * ISOMETRIC_WALK_DIVISIONS, ISOMETRIC_WALK_DIVISIONS));
        Assertions.assertEquals(1, reread.get(Rocks.KEY).getCells().size());
    }

    @Test
    void write_should_keep_the_boundary_tiles_a_selector_placed_on_square_and_isometric_maps() throws IOException {
        for (GridTopology cornerGrid : List.of(new SquareGridTopology(SQUARE_CELL_SIZE, TILED_COLUMNS + 1, TILED_ROWS + 1),
                                               new IsometricGridTopology(ISOMETRIC_CELL_WIDTH, SQUARE_CELL_SIZE, TILED_COLUMNS + 1, TILED_ROWS + 1))) {
            MapModel original = createTiledMap(cornerGrid);
            byte[] written = this.writer.write(original);
            MapModel reread = this.loader.read(written, "tiled.json");
            TerrainLayer finalTiles = reread.getTerrain().findLayer(TerrainLayerKey.FINAL_TILE);
            List<String> rows = JsonObjectReader.parse(written, "tiled.json").getObject("terrain").getTextList("tiles");
            List<String> lines = new String(written, StandardCharsets.UTF_8).lines().map(String::strip).toList();

            assertEqualMaps(original, reread);
            Assertions.assertArrayEquals(written, this.writer.write(reread));
            Assertions.assertNotNull(finalTiles);
            Assertions.assertEquals(0, finalTiles.get(0, 0), "lowland alone");
            Assertions.assertEquals(WATER_TILE, finalTiles.get(TILED_COLUMNS - 1, 0), "water alone");
            Assertions.assertEquals(WATER_TILE + SECOND_AND_THIRD_CORNER_CASE, finalTiles.get(TILED_COLUMNS / 2 - 1, 0), "the boundary");
            Assertions.assertEquals(1, rows.stream().map(String::length).distinct().count(), "the columns are aligned");
            Assertions.assertTrue(lines.contains("\"" + rows.getLast() + "\""), "each row is on a line of its own");
        }
    }

    @Test
    void write_should_name_what_the_format_cannot_hold() throws IOException {
        StandardMapData triggers = this.loader.read(ISOMETRIC_MAP.getBytes(StandardCharsets.UTF_8), "atoll.json").get(StandardMapData.KEY);
        StandardMapData empty = new StandardMapData("meadow", List.of(), List.of(), List.of());
        StandardMapData rockLegend = new StandardMapData("meadow", Map.of('#', new StandardMapTile(List.of(), false, 1)), List.of(), List.of(),
                                                         List.of());
        TerrainGrid mixedTerrain = createSquareTerrain();
        JsonMapWriter typeless = new JsonMapWriter(new JsonTriggerTypes.Builder().build(), JsonMapSections.STANDARD);

        mixedTerrain.setBuildable(1, 0, true);

        MapModel twoNeutralSlots = new MapModel.Builder("two", createSquareTerrain()).addNeutralSlot(2).addNeutralSlot(3).set(StandardMapData.KEY, empty)
                                                                                     .build();
        MapModel mixedTiles = new MapModel.Builder("mixed", mixedTerrain).addNeutralSlot(2).set(StandardMapData.KEY, empty).build();
        MapModel bare = new MapModel.Builder("bare", createSquareTerrain()).addNeutralSlot(2).build();
        MapModel unknownCode = new MapModel.Builder("unknown", createSquareTerrain()).addNeutralSlot(2).set(StandardMapData.KEY, rockLegend).build();
        MapModel triggered = new MapModel.Builder("triggered", createSquareTerrain()).addNeutralSlot(2).set(StandardMapData.KEY, triggers).build();

        this.assertRefused(twoNeutralSlots, "neutralSlot");
        this.assertRefused(mixedTiles, "terrain.rows[0]");
        this.assertRefused(bare, StandardMapData.KEY.getName());
        this.assertRefused(unknownCode, "terrain.rows[0]");
        Assertions.assertTrue(Assertions.assertThrows(IOException.class, () -> typeless.write(triggered)).getMessage().contains("triggers[0].conditions[0]"));
        Assertions.assertDoesNotThrow(() -> this.writer.write(triggered));
    }

    @Test
    void sections_should_refuse_the_name_of_an_engine_field() {
        JsonMapSections.Builder sections = new JsonMapSections.Builder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> sections.addSection("units", JsonMapWriterTest::ignoreSection, map -> null));
        Assertions.assertSame(sections, sections.addSection("rocks", JsonMapWriterTest::ignoreSection, map -> null));
    }

    private void assertRefused(@NotNull MapModel map, @NotNull String field) {
        IOException exception = Assertions.assertThrows(IOException.class, () -> this.writer.write(map));

        Assertions.assertTrue(exception.getMessage().contains(field), exception.getMessage());
    }

    /**
     * Creates the terrain of a square map of 2 x 1 tiles of the code {@code .}, walk divisions {@code 1}.
     */
    private static @NotNull TerrainGrid createSquareTerrain() {
        GridTopology grid = new SquareGridTopology(SQUARE_CELL_SIZE, 2, 1);
        TerrainGrid terrain = new TerrainGrid(grid, grid);
        TerrainLayer tiles = terrain.addLayer(TerrainLayerKey.TILE);

        tiles.set(0, 0, '.');
        tiles.set(1, 0, '.');

        return terrain;
    }

    /**
     * Creates a map of lowland on the left and water on the right whose final tiles a {@link StandardBoundaryTileSelector} selects.
     *
     * @param cornerGrid the corner grid of the map, one column and row more than its cells
     * @return the created {@link MapModel} instance
     */
    private static @NotNull MapModel createTiledMap(@NotNull GridTopology cornerGrid) {
        GridTopology grid = cornerGrid instanceof SquareGridTopology ? new SquareGridTopology(SQUARE_CELL_SIZE, TILED_COLUMNS, TILED_ROWS)
                                                                     : new IsometricGridTopology(ISOMETRIC_CELL_WIDTH, SQUARE_CELL_SIZE, TILED_COLUMNS, TILED_ROWS);
        TerrainLayer grounds = new TerrainLayer(cornerGrid, TerrainLayerKey.TILE.getMaximumValue());
        TerrainGrid terrain = new TerrainGrid(grid, grid);
        TerrainLayer codes = terrain.addLayer(TerrainLayerKey.TILE);
        Map<Character, int[]> pictures = new LinkedHashMap<>();

        pictures.put('.', new int[]{0});
        pictures.put('~', IntStream.range(WATER_TILE, WATER_TILE + WATER_TILE_COUNT).toArray());

        for (int row = 0; row <= TILED_ROWS; row++) {
            for (int column = 0; column <= TILED_COLUMNS; column++) {
                grounds.set(column, row, column < TILED_COLUMNS / 2 ? '.' : '~');
            }
        }

        for (int row = 0; row < TILED_ROWS; row++) {
            for (int column = 0; column < TILED_COLUMNS; column++) {
                codes.set(column, row, column < TILED_COLUMNS / 2 ? '.' : '~');
            }
        }

        new StandardBoundaryTileSelector(new TilesetLegend(pictures)).selectTiles(grounds, terrain.addLayer(TerrainLayerKey.FINAL_TILE));

        return new MapModel.Builder("tiled", terrain).addNeutralSlot(2)
                                                     .set(StandardMapData.KEY, new StandardMapData("sea", List.of(), List.of(), List.of()))
                                                     .build();
    }

    private static void assertEqualMaps(@NotNull MapModel expected, @NotNull MapModel actual) {
        TerrainGrid expectedTerrain = expected.getTerrain();
        TerrainGrid actualTerrain = actual.getTerrain();

        Assertions.assertEquals(expected.getName(), actual.getName());
        Assertions.assertEquals(expected.getTopology().getClass(), actual.getTopology().getClass());
        Assertions.assertEquals(expected.getTopology().getCellWidth(), actual.getTopology().getCellWidth());
        Assertions.assertEquals(expected.getTopology().getCellHeight(), actual.getTopology().getCellHeight());
        Assertions.assertEquals(expectedTerrain.getWalkGrid().getColumnCount(), actualTerrain.getWalkGrid().getColumnCount());
        Assertions.assertEquals(expectedTerrain.getMovementLayers(), actualTerrain.getMovementLayers());
        Assertions.assertEquals(expectedTerrain.getLayerKeys().size(), actualTerrain.getLayerKeys().size());

        for (int index = 0; index < expectedTerrain.getLayerKeys().size(); index++) {
            TerrainLayerKey key = expectedTerrain.getLayerKeys().get(index);
            TerrainLayer expectedLayer = expectedTerrain.findLayer(key);
            TerrainLayer actualLayer = actualTerrain.findLayer(actualTerrain.getLayerKeys().get(index));

            Assertions.assertEquals(key.getName(), actualTerrain.getLayerKeys().get(index).getName());
            Assertions.assertNotNull(expectedLayer);
            Assertions.assertNotNull(actualLayer);

            for (int row = 0; row < expectedLayer.getGrid().getRowCount(); row++) {
                for (int column = 0; column < expectedLayer.getGrid().getColumnCount(); column++) {
                    Assertions.assertEquals(expectedLayer.get(column, row), actualLayer.get(column, row), key + " at " + column + "," + row);
                }
            }
        }

        Assertions.assertEquals(expected.getNeutralSlots(), actual.getNeutralSlots());
        Assertions.assertEquals(expected.getStartLocations().size(), actual.getStartLocations().size());

        for (int index = 0; index < expected.getStartLocations().size(); index++) {
            StartLocation expectedLocation = expected.getStartLocations().get(index);
            StartLocation actualLocation = actual.getStartLocations().get(index);

            Assertions.assertEquals(expectedLocation.getSlotIndex(), actualLocation.getSlotIndex());
            Assertions.assertEquals(expectedLocation.getX(), actualLocation.getX());
            Assertions.assertEquals(expectedLocation.getY(), actualLocation.getY());
        }

        Assertions.assertEquals(expected.getPreplacedUnits().size(), actual.getPreplacedUnits().size());

        for (int index = 0; index < expected.getPreplacedUnits().size(); index++) {
            PreplacedUnit expectedUnit = expected.getPreplacedUnits().get(index);
            PreplacedUnit actualUnit = actual.getPreplacedUnits().get(index);

            Assertions.assertSame(expectedUnit.getType(), actualUnit.getType());
            Assertions.assertEquals(expectedUnit.getOwnerSlotIndex(), actualUnit.getOwnerSlotIndex());
            Assertions.assertEquals(expectedUnit.getX(), actualUnit.getX());
            Assertions.assertEquals(expectedUnit.getY(), actualUnit.getY());
            Assertions.assertSame(expectedUnit.findResourceKind(), actualUnit.findResourceKind());
            Assertions.assertEquals(expectedUnit.getResourceAmount(), actualUnit.getResourceAmount());
        }

        StandardMapData expectedData = expected.get(StandardMapData.KEY);
        StandardMapData actualData = actual.get(StandardMapData.KEY);

        Assertions.assertEquals(expectedData.getTilesetName(), actualData.getTilesetName());
        Assertions.assertEquals(expectedData.getLocations().size(), actualData.getLocations().size());

        for (int index = 0; index < expectedData.getLocations().size(); index++) {
            RectangleRegion expectedLocation = expectedData.getLocations().get(index);
            RectangleRegion actualLocation = actualData.getLocations().get(index);

            Assertions.assertEquals(expectedLocation.getName(), actualLocation.getName());
            Assertions.assertEquals(List.of(expectedLocation.getLeft(), expectedLocation.getTop(), expectedLocation.getRight(), expectedLocation.getBottom()),
                                    List.of(actualLocation.getLeft(), actualLocation.getTop(), actualLocation.getRight(), actualLocation.getBottom()));
        }

        Assertions.assertEquals(expectedData.getVariables().size(), actualData.getVariables().size());

        for (int index = 0; index < expectedData.getVariables().size(); index++) {
            TriggerVariable expectedVariable = expectedData.getVariables().get(index);
            TriggerVariable actualVariable = actualData.getVariables().get(index);

            Assertions.assertEquals(expectedVariable.getName(), actualVariable.getName());
            Assertions.assertSame(expectedVariable.getScope(), actualVariable.getScope());
            Assertions.assertEquals(expectedVariable.getStartValue(), actualVariable.getStartValue());
        }

        Assertions.assertEquals(expectedData.getTriggers().size(), actualData.getTriggers().size());

        for (int index = 0; index < expectedData.getTriggers().size(); index++) {
            Trigger expectedTrigger = expectedData.getTriggers().get(index);
            Trigger actualTrigger = actualData.getTriggers().get(index);

            Assertions.assertEquals(expectedTrigger.isForAllPlayers(), actualTrigger.isForAllPlayers());
            Assertions.assertEquals(expectedTrigger.getPlayerSlots(), actualTrigger.getPlayerSlots());
            Assertions.assertEquals(expectedTrigger.isRepeating(), actualTrigger.isRepeating());
            Assertions.assertEquals(expectedTrigger.getRecords().getConditionCount(), actualTrigger.getRecords().getConditionCount());
            Assertions.assertEquals(expectedTrigger.getRecords().getActionCount(), actualTrigger.getRecords().getActionCount());

            for (int condition = 0; condition < expectedTrigger.getRecords().getConditionCount(); condition++) {
                Assertions.assertSame(expectedTrigger.getRecords().getCondition(condition).getClass(),
                                      actualTrigger.getRecords().getCondition(condition).getClass());
            }

            for (int action = 0; action < expectedTrigger.getRecords().getActionCount(); action++) {
                Assertions.assertSame(expectedTrigger.getRecords().getAction(action).getClass(), actualTrigger.getRecords().getAction(action).getClass());
            }
        }
    }
}

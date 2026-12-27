package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.map.MapDataKey;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.PreplacedUnit;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.*;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Tests that {@link JsonMapLoader} reads maps of the engine map format and names the broken field of a broken map.
 */
final class JsonMapLoaderTest {
    private static final @NotNull String MINIMAL_MAP = """
                                                       {"format": "sc4j-map", "version": 1, "name": "tiny", "tileset": "meadow",
                                                        "grid": {"shape": "square", "cellWidth": 32, "cellHeight": 32, "columns": 2, "rows": 2,
                                                                 "walkDivisions": 4},
                                                        "neutralSlot": 2,
                                                        "terrain": {"legend": {".": {"passable": ["sc4j:ground"], "buildable": true}, "#": {}},
                                                                    "rows": [".#", ".."]}%s}
                                                       """;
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
                                                          "triggers": [{"players": "all",
                                                                        "conditions": [{"type": "elapsed-ticks", "comparison": "at-most", "amount": 5}],
                                                                        "actions": [{"type": "victory"}, {"type": "draw"}]}]}
                                                         """;

    private static final int SCOUT_HIT_POINTS = 55;
    /**
     * The walk divisions of the minimal map.
     */
    private static final int WALK_DIVISIONS = 4;

    private final @NotNull UnitType scout;
    private final @NotNull ResourceKind gold;

    private final @NotNull ContentRegistry content;
    private final @NotNull JsonMapLoader loader;

    JsonMapLoaderTest() {
        UnitType mine = new UnitType(ContentId.of("test", "gold-mine"));

        this.scout = new UnitType(ContentId.of("test", "scout"));
        this.gold  = new ResourceKind(ContentId.of("test", "gold"));

        this.content = new ContentRegistry();
        this.loader  = new JsonMapLoader(this.content);

        this.content.register(mine);
        this.content.register(this.scout);
        this.content.register(this.gold);
        this.content.register(new MovementLayer(ContentId.of("test", "naval")));
    }

    @Test
    void read_should_return_the_model_of_the_skirmish_map() throws IOException {
        MapModel map = this.loader.read(MapTestResources.read(MapTestResources.TWIN_ROCKS), MapTestResources.TWIN_ROCKS);
        TerrainGrid terrain = map.getTerrain();
        StandardMapData data = map.get(StandardMapData.KEY);
        List<PreplacedUnit> units = map.getPreplacedUnits();

        Assertions.assertEquals("Twin Rocks", map.getName());
        Assertions.assertEquals("meadow", data.getTilesetName());
        Assertions.assertSame(terrain.getTileGrid(), map.getTopology());
        Assertions.assertEquals(48, terrain.getTileGrid().getColumnCount());
        Assertions.assertEquals(32, terrain.getTileGrid().getCellWidth());
        Assertions.assertEquals(8, terrain.getWalkGrid().getCellWidth());
        Assertions.assertTrue(terrain.isPassable(MovementLayer.GROUND, 10 * 4, 10 * 4));
        Assertions.assertFalse(terrain.isPassable(MovementLayer.GROUND, 20 * 4, 20 * 4));
        Assertions.assertEquals(1, terrain.getElevation(20 * 4, 20 * 4));
        Assertions.assertFalse(terrain.isBuildable(0, 5));
        Assertions.assertTrue(terrain.isBuildable(5, 5));
        Assertions.assertEquals(2, map.getStartLocations().size());
        Assertions.assertEquals(1, map.getStartLocations().get(1).getSlotIndex());
        Assertions.assertEquals(List.of(2), map.getNeutralSlots());
        Assertions.assertEquals(5, units.size());
        Assertions.assertEquals(4, units.stream().filter(unit -> unit.getResourceKind() != null).count());
        Assertions.assertSame(this.gold, units.getFirst().getResourceKind());
        Assertions.assertEquals(2, units.getFirst().getOwnerSlotIndex());
        Assertions.assertSame(this.scout, units.getLast().getType());
        Assertions.assertNull(units.getLast().getResourceKind());
        Assertions.assertNotNull(data.findLocation("center"));

        List<Trigger> triggers = data.getTriggers();

        Assertions.assertEquals(4, triggers.size());
        Assertions.assertInstanceOf(UnitCountCondition.class, triggers.getFirst().getRecords().getCondition(0));
        Assertions.assertInstanceOf(DisplayTextAction.class, triggers.get(2).getRecords().getAction(0));
        Assertions.assertTrue(triggers.get(3).isRepeating());
        Assertions.assertEquals(List.of(0, 1), triggers.get(3).getPlayerSlots());

        UnitCountCondition center = Assertions.assertInstanceOf(UnitCountCondition.class, triggers.get(3).getRecords().getCondition(0));

        Assertions.assertSame(data.findLocation("center"), center.getUnits().getRegion());
    }

    @Test
    void read_should_read_a_repeating_trigger_and_its_repeat_action() throws IOException {
        Trigger trigger = this.read(", \"triggers\": [{\"players\": \"all\", \"repeating\": true, \"actions\": [{\"type\": \"repeat-trigger\"}]}]")
                              .get(StandardMapData.KEY)
                              .getTriggers()
                              .getFirst();

        Assertions.assertTrue(trigger.isRepeating());
        Assertions.assertSame(RepeatTriggerAction.INSTANCE, trigger.getRecords().getAction(0));
    }

    @Test
    void read_should_read_a_move_location_action_with_its_destination_and_unit_filter() throws IOException {
        StandardMapData data = this.read("""
                                         , "locations": [{"name": "gate", "left": 0, "top": 0, "right": 31, "bottom": 31},
                                                         {"name": "yard", "left": 32, "top": 32, "right": 63, "bottom": 63}],
                                         "triggers": [{"players": "all", "actions": [{"type": "move-location", "destination": "gate",
                                                                                      "unitType": "test:scout", "location": "yard"}]}]
                                         """).get(StandardMapData.KEY);
        MoveRegionAction move = Assertions.assertInstanceOf(MoveRegionAction.class, data.getTriggers().getFirst().getRecords().getAction(0));

        Assertions.assertSame(data.findLocation("gate"), move.getRegion());
        Assertions.assertSame(data.findLocation("yard"), move.getUnits().getRegion());
        Assertions.assertSame(this.scout, move.getUnits().getUnitType());
    }

    @Test
    void read_should_refuse_a_map_of_another_format_version() {
        byte[] other = MINIMAL_MAP.formatted("").replace("\"version\": 1", "\"version\": 2").getBytes(StandardCharsets.UTF_8);
        IOException version = Assertions.assertThrows(IOException.class, () -> this.loader.read(other, "other.json"));

        Assertions.assertTrue(version.getMessage().contains("version " + JsonMapLoader.VERSION), version.getMessage());
    }

    @Test
    void read_should_keep_the_tile_codes_of_the_terrain_rows_in_the_tile_layer() throws IOException {
        TerrainLayer tiles = this.read("").getTerrain().findLayer(TerrainLayerKey.TILE);

        Assertions.assertNotNull(tiles);
        Assertions.assertEquals(2, tiles.getGrid().getColumnCount());
        Assertions.assertEquals(2, tiles.getGrid().getRowCount());
        Assertions.assertEquals('.', tiles.get(0, 0));
        Assertions.assertEquals('#', tiles.get(1, 0));
        Assertions.assertEquals('.', tiles.get(1, 1));
    }

    @Test
    void read_should_keep_the_final_tiles_beside_the_tile_codes() throws IOException {
        TerrainGrid terrain = this.loader.read(createTiledMap("[\"  7 104\", \"0  65535 \"]"), "tiled.json").getTerrain();
        TerrainLayer finalTiles = terrain.findLayer(TerrainLayerKey.FINAL_TILE);
        TerrainLayer codes = terrain.findLayer(TerrainLayerKey.TILE);

        Assertions.assertNotNull(finalTiles);
        Assertions.assertNotNull(codes);
        Assertions.assertEquals(7, finalTiles.get(0, 0));
        Assertions.assertEquals(104, finalTiles.get(1, 0));
        Assertions.assertEquals(0, finalTiles.get(0, 1));
        Assertions.assertEquals(TerrainLayerKey.LARGEST_MAXIMUM_VALUE, finalTiles.get(1, 1));
        Assertions.assertEquals('#', codes.get(1, 0));
        Assertions.assertTrue(terrain.isBuildable(0, 0));
        Assertions.assertFalse(terrain.isBuildable(1, 0));

        Assertions.assertNull(this.read("").getTerrain().findLayer(TerrainLayerKey.FINAL_TILE), "a map without final tiles");
    }

    @Test
    void read_should_name_the_broken_final_tiles_of_a_map() {
        this.assertBrokenTiles("[\"1 2\"]", "terrain.tiles: 1 rows for 2 grid rows");
        this.assertBrokenTiles("[\"1 2\", \"3\"]", "terrain.tiles[1]: 1 final tiles for 2 grid columns");
        this.assertBrokenTiles("[\"\", \"3 4\"]", "terrain.tiles[0]: 0 final tiles for 2 grid columns");
        this.assertBrokenTiles("[\"1 2\", \"3 -4\"]", "terrain.tiles[1]: the final tile -4 of the column 1");
        this.assertBrokenTiles("[\"1 .\", \"3 4\"]", "terrain.tiles[0]: the final tile . of the column 1");
        this.assertBrokenTiles("[\"65536 2\", \"3 4\"]", "is not a number of 0 to 65535");
        this.assertBrokenTiles("[[1, 2], [3, 4]]", "terrain.tiles[0]");
        this.assertBrokenTiles("[\"1 2\", \"3 4\"], \"tile\": []", "terrain.tile: unknown field");
    }

    @Test
    void read_should_apply_content_settings_through_the_schema() throws IOException {
        String settings = ", \"content\": {\"units\": {\"test:scout\": {\"hitPoints\": 55, \"movementLayer\": \"sc4j:air\"}}}," +
                          " \"playerContent\": [{\"slot\": 1, \"units\": {\"test:scout\": {\"available\": false}}}]";
        MapModel map = this.read(settings);
        GameContent content = GameContent.create(this.content.build(), 2);

        map.getContentSettings().apply(content);

        Assertions.assertEquals(SCOUT_HIT_POINTS, content.getTable(UnitType.KIND).get(UnitProperties.HIT_POINTS, this.scout));
        Assertions.assertSame(MovementLayer.AIR, content.getTable(UnitType.KIND).get(UnitProperties.MOVEMENT_LAYER, this.scout));
        Assertions.assertTrue(content.getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_AVAILABLE, new Player(0), this.scout));
        Assertions.assertFalse(content.getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_AVAILABLE, new Player(1), this.scout));
        Assertions.assertTrue(this.read("").getContentSettings().isEmpty());

        this.assertBroken(", \"content\": {\"castles\": {}}", "content.castles");
        this.assertBroken(", \"content\": {\"units\": {\"test:scout\": {\"speed\": 1}}}", "content.units.test:scout.speed");
        this.assertBroken(", \"playerContent\": [{\"slot\": 0, \"units\": {\"test:scout\": {\"hitPoints\": 1}}}]", "hitPoints");
    }

    @Test
    void read_should_keep_the_kind_of_an_emptied_container() throws IOException {
        MapModel map = this.read(", \"resources\": [{\"type\": \"test:gold-mine\", \"kind\": \"test:gold\", \"amount\": 0, \"x\": 1, \"y\": 1}]");
        PreplacedUnit container = map.getPreplacedUnits().getFirst();

        Assertions.assertSame(this.gold, container.getResourceKind());
        Assertions.assertEquals(0, container.getResourceAmount());
    }

    @Test
    void read_should_name_the_broken_field_of_a_map() throws IOException {
        Assertions.assertEquals(2, this.read("").getTerrain().getTileGrid().getRowCount());

        this.assertBroken(", \"units\": [{\"type\": \"castle\", \"slot\": 0, \"x\": 1, \"y\": 1}]", "units[0].type");
        this.assertBroken(", \"units\": [{\"type\": \"test:scout\", \"slot\": 0, \"x\": 64, \"y\": 1}]", "units[0]: the position");
        this.assertBroken(", \"extra\": 1", "extra");
        this.assertBroken(", \"triggers\": [{\"players\": \"all\", \"actions\": [{\"type\": \"explode\"}]}]", "triggers[0].actions[0].type");
        this.assertBroken(", \"triggers\": [{\"players\": [], \"actions\": []}]", "triggers[0].players");
        this.assertBroken(", \"victory\": \"conquest\"", "victory");
        this.assertBroken(", \"resources\": [{\"type\": \"test:gold-mine\", \"kind\": \"test:gold\", \"amount\": -1, \"x\": 1, \"y\": 1}]",
                          "resources[0].amount");

        byte[] otherFormat = "{\"format\": \"other\", \"version\": 1}".getBytes(StandardCharsets.UTF_8);
        IOException format = Assertions.assertThrows(IOException.class, () -> this.loader.read(otherFormat, "other.json"));

        Assertions.assertTrue(format.getMessage().contains("sc4j-map"));
    }

    @Test
    void read_should_refuse_an_unknown_field_of_every_object_of_the_map() {
        this.assertUnknown(", \"extra\": 1", "tiny.json.extra");
        this.assertUnknown(", \"startLocations\": [{\"slot\": 0, \"x\": 1, \"y\": 1, \"team\": 1}]", "startLocations[0].team");
        this.assertUnknown(", \"units\": [{\"type\": \"test:scout\", \"slot\": 0, \"x\": 1, \"y\": 1, \"level\": 1}]", "units[0].level");
        this.assertUnknown(", \"resources\": [{\"type\": \"test:gold-mine\", \"kind\": \"test:gold\", \"amount\": 1, \"x\": 1, \"y\": 1, \"slot\": 0}]",
                           "resources[0].slot");
        this.assertUnknown(", \"locations\": [{\"name\": \"a\", \"left\": 0, \"top\": 0, \"right\": 1, \"bottom\": 1, \"width\": 1}]",
                           "locations[0].width");
        this.assertUnknown(", \"variables\": [{\"name\": \"a\", \"start\": 1}]", "variables[0].start");
        this.assertUnknown(", \"triggers\": [{\"players\": \"all\", \"repeat\": true}]", "triggers[0].repeat");
        this.assertUnknown(", \"triggers\": [{\"players\": \"all\", \"conditions\": [{\"type\": \"always\", \"amount\": 1}]}]",
                           "triggers[0].conditions[0].amount");
        this.assertUnknown(", \"triggers\": [{\"players\": \"all\", \"actions\": [{\"type\": \"wait\", \"amount\": 1, \"timer\": 1}]}]",
                           "triggers[0].actions[0].timer");
        this.assertUnknown(", \"variables\": [{\"name\": \"a\"}], \"triggers\": [{\"players\": \"all\", \"actions\": [" +
                           "{\"type\": \"set-variable\", \"variable\": \"a\", \"player\": 0}]}]", "triggers[0].actions[0].player");

        String gridded = MINIMAL_MAP.formatted("").replace("\"columns\": 2", "\"columns\": 2, \"depth\": 1");
        String legend = MINIMAL_MAP.formatted("").replace("\"buildable\": true", "\"buildable\": true, \"color\": 1");

        this.assertUnknown(gridded.getBytes(StandardCharsets.UTF_8), "grid.depth");
        this.assertUnknown(legend.getBytes(StandardCharsets.UTF_8), "color");
    }

    @Test
    void read_should_read_the_trigger_variables() throws IOException {
        StandardMapData data = this.read("""
                                         , "variables": [{"name": "wave", "value": 1}, {"name": "kills", "scope": "player"}],
                                         "triggers": [{"players": "all", "actions": [{"type": "set-variable", "variable": "kills", "player": "all",
                                                                                      "operation": "add", "amount": 2}]}]
                                         """).get(StandardMapData.KEY);
        TriggerVariable wave = data.getVariables().getFirst();
        TriggerVariable kills = data.getVariables().getLast();
        SetVariableAction set = Assertions.assertInstanceOf(SetVariableAction.class, data.getTriggers().getFirst().getRecords().getAction(0));

        Assertions.assertEquals("wave", wave.getName());
        Assertions.assertSame(TriggerVariableScope.GAME, wave.getScope());
        Assertions.assertEquals(1, wave.getStartValue());
        Assertions.assertSame(TriggerVariableScope.PLAYER, kills.getScope());
        Assertions.assertEquals(0, kills.getStartValue());
        Assertions.assertSame(kills, set.getVariable());
        Assertions.assertSame(PlayerSelector.ALL, set.getPlayer());
        Assertions.assertSame(ValueOperation.ADD, set.getOperation());

        this.assertBroken(", \"variables\": [{\"name\": \"a\"}, {\"name\": \"a\"}]", "variables[1].name");
        this.assertBroken(", \"variables\": [{\"name\": \"a\", \"scope\": \"team\"}]", "variables[0].scope");
        this.assertBroken(", \"triggers\": [{\"players\": \"all\", \"actions\": [{\"type\": \"set-variable\", \"variable\": \"b\"}]}]",
                          "triggers[0].actions[0].variable");
    }

    @Test
    void read_should_let_a_trigger_type_name_what_a_mod_section_holds() throws IOException {
        MapDataKey<String> bannerKey = MapDataKey.of("test:banner", String.class);
        JsonMapSections sections = new JsonMapSections.Builder()
                .addSection("banner", (value, location, terrain, map, types) -> map.set(bannerKey, JsonObjectReader.toText(value, location)),
                            map -> null)
                .build();
        JsonTriggerTypes types = JsonTriggerTypes.createStandardBuilder()
                                                 .addAction("show-banner",
                                                            fields -> new DisplayTextAction(PlayerSelector.CURRENT, fields.requireMapData(bannerKey)),
                                                            (action, fields) -> false)
                                                 .build();
        String map = MINIMAL_MAP.formatted(", \"triggers\": [{\"players\": \"all\", \"actions\": [{\"type\": \"show-banner\"}]}], " +
                                           "\"banner\": \"Hold\"");
        StandardMapData data = new JsonMapLoader(this.content, types, sections).read(map.getBytes(StandardCharsets.UTF_8), "banner.json")
                                                                               .get(StandardMapData.KEY);
        DisplayTextAction action = Assertions.assertInstanceOf(DisplayTextAction.class, data.getTriggers().getFirst().getRecords().getAction(0));

        Assertions.assertEquals("Hold", action.getText());
    }

    @Test
    void read_should_build_an_isometric_terrain_with_a_passability_per_movement_layer() throws IOException {
        MapModel map = this.loader.read(ISOMETRIC_MAP.getBytes(StandardCharsets.UTF_8), "atoll.json");
        TerrainGrid terrain = map.getTerrain();
        MovementLayer naval = this.content.getTypes(MovementLayer.KIND).find(ContentId.of("test", "naval"));
        Trigger trigger = map.get(StandardMapData.KEY).getTriggers().getFirst();

        Assertions.assertNotNull(naval);
        Assertions.assertInstanceOf(IsometricGridTopology.class, map.getTopology());
        Assertions.assertEquals(3, map.getTopology().getColumnCount());
        Assertions.assertEquals(6, terrain.getWalkGrid().getColumnCount());
        Assertions.assertEquals(map.getTopology().getWorldWidth(), terrain.getWalkGrid().getWorldWidth());
        Assertions.assertTrue(terrain.isPassable(MovementLayer.GROUND, 1, 1));
        Assertions.assertFalse(terrain.isPassable(naval, 1, 1));
        Assertions.assertTrue(terrain.isPassable(naval, 2, 0));
        Assertions.assertFalse(terrain.isPassable(MovementLayer.GROUND, 2, 0));
        Assertions.assertFalse(terrain.isPassable(naval, 4, 0));
        Assertions.assertEquals(3, terrain.getElevation(5, 1));
        Assertions.assertTrue(terrain.isBuildable(0, 0));
        Assertions.assertFalse(terrain.isBuildable(1, 0));
        Assertions.assertEquals(0, map.findStartLocation(0).getSlotIndex());

        ElapsedTimeCondition elapsed = Assertions.assertInstanceOf(ElapsedTimeCondition.class, trigger.getRecords().getCondition(0));
        OutcomeAction victory = Assertions.assertInstanceOf(OutcomeAction.class, trigger.getRecords().getAction(0));

        Assertions.assertSame(Comparison.AT_MOST, elapsed.getComparison());
        Assertions.assertEquals(5, elapsed.getTime());
        Assertions.assertSame(PlayerOutcome.VICTORY, victory.getOutcome());
        Assertions.assertSame(PlayerOutcome.DRAW, Assertions.assertInstanceOf(OutcomeAction.class, trigger.getRecords().getAction(1)).getOutcome());
    }

    @Test
    void read_should_pass_a_mod_section_the_unsealed_terrain_and_the_map_builder() throws IOException {
        JsonMapSections sections = new JsonMapSections.Builder().addSection("rocks", JsonMapLoaderTest::readRocks, map -> null).build();
        JsonMapLoader loader = new JsonMapLoader(this.content, JsonTriggerTypes.STANDARD, sections);
        String rocks = MINIMAL_MAP.formatted(", \"rocks\": [{\"column\": 0, \"row\": 1}]");
        MapModel map = loader.read(rocks.getBytes(StandardCharsets.UTF_8), "rocks.json");

        Assertions.assertTrue(map.getTerrain().isSealed());
        Assertions.assertFalse(map.getTerrain().isBuildable(0, 1));
        Assertions.assertTrue(map.getTerrain().isBuildable(1, 1));
        Assertions.assertFalse(map.getTerrain().isPassable(MovementLayer.GROUND, 0, WALK_DIVISIONS));
        Assertions.assertTrue(map.getTerrain().isPassable(MovementLayer.GROUND, WALK_DIVISIONS, WALK_DIVISIONS));
        Assertions.assertThrows(IOException.class, () -> this.loader.read(rocks.getBytes(StandardCharsets.UTF_8), "rocks.json"));
    }

    /**
     * Reads a test section of rocks, each a tile that units do not pass and buildings do not take.
     */
    private static void readRocks(@NotNull Object value, @NotNull String location, @NotNull TerrainGrid terrain, MapModel.@NotNull Builder map,
                                  @NotNull PropertyReadContext types) throws IOException {
        List<?> rocks = JsonObjectReader.toArray(value, location);

        for (int index = 0; index < rocks.size(); index++) {
            JsonObjectReader rock = JsonObjectReader.of(rocks.get(index), JsonObjectReader.getElementLocation(location, index));
            int column = rock.getInt("column");
            int row = rock.getInt("row");

            terrain.setBuildable(column, row, false);

            for (int walkRow = row * WALK_DIVISIONS; walkRow < (row + 1) * WALK_DIVISIONS; walkRow++) {
                for (int walkColumn = column * WALK_DIVISIONS; walkColumn < (column + 1) * WALK_DIVISIONS; walkColumn++) {
                    terrain.setPassable(MovementLayer.GROUND, walkColumn, walkRow, false);
                }
            }
        }
    }

    private @NotNull MapModel read(@NotNull String extra) throws IOException {
        return this.loader.read(MINIMAL_MAP.formatted(extra).getBytes(StandardCharsets.UTF_8), "tiny.json");
    }

    /**
     * Creates the contents of the minimal map with a value of the field {@code terrain.tiles}.
     */
    private static byte @NotNull [] createTiledMap(@NotNull String tiles) {
        return MINIMAL_MAP.formatted("").replace("\"terrain\": {", "\"terrain\": {\"tiles\": " + tiles + ", ").getBytes(StandardCharsets.UTF_8);
    }

    private void assertBrokenTiles(@NotNull String tiles, @NotNull String message) {
        IOException exception = Assertions.assertThrows(IOException.class, () -> this.loader.read(createTiledMap(tiles), "tiled.json"));

        Assertions.assertTrue(exception.getMessage().contains(message), exception.getMessage());
    }

    private void assertUnknown(@NotNull String extra, @NotNull String field) {
        this.assertUnknown(MINIMAL_MAP.formatted(extra).getBytes(StandardCharsets.UTF_8), field);
    }

    private void assertUnknown(byte @NotNull [] map, @NotNull String field) {
        IOException exception = Assertions.assertThrows(IOException.class, () -> this.loader.read(map, "tiny.json"));

        Assertions.assertTrue(exception.getMessage().contains(field + ": unknown field"), exception.getMessage());
    }

    private void assertBroken(@NotNull String extra, @NotNull String field) {
        IOException exception = Assertions.assertThrows(IOException.class, () -> this.read(extra));

        Assertions.assertTrue(exception.getMessage().contains(field), exception.getMessage());
    }
}

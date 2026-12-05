package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.PreplacedUnit;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.Trigger;
import org.fogofwarlabs.sc4j.engine.trigger.action.DisplayTextAction;
import org.fogofwarlabs.sc4j.engine.trigger.action.MoveRegionAction;
import org.fogofwarlabs.sc4j.engine.trigger.action.OutcomeAction;
import org.fogofwarlabs.sc4j.engine.trigger.action.RepeatTriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Tests the engine map format: the skirmish map reads into its terrain, start locations, preplaced units, resources, locations and triggers,
 * a move-location action reads its destination and unit filter, an emptied container keeps its kind, broken maps fail with the location of the
 * broken field, and maps of another format version are refused.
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

    private @NotNull MapModel read(@NotNull String extra) throws IOException {
        return this.loader.read(MINIMAL_MAP.formatted(extra).getBytes(StandardCharsets.UTF_8), "tiny.json");
    }

    private void assertBroken(@NotNull String extra, @NotNull String field) {
        IOException exception = Assertions.assertThrows(IOException.class, () -> this.read(extra));

        Assertions.assertTrue(exception.getMessage().contains(field), exception.getMessage());
    }
}

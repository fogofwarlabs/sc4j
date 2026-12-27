package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.map.MapDataKey;
import org.fogofwarlabs.sc4j.engine.map.MapDataView;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.SetRelationAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ConstantCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.VariableCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Tests that {@link JsonTriggerTypes} reads and writes the engine conditions, actions and player selectors by their fields and takes a game's own
 * types.
 */
final class JsonTriggerTypesTest {
    private static final int SWITCH = 3;
    private static final int MAP_TILES = 4;

    /**
     * The data of a game's own map extension: the switch of a map without one.
     */
    private static final @NotNull MapDataKey<Integer> SWITCH_KEY = MapDataKey.of("test:switch", Integer.class);

    /**
     * A game's own selector: the players of a parity of slot.
     */
    private static final class ParitySelector implements PlayerSelector {
        private final int parity;

        private ParitySelector(int parity) {
            this.parity = parity;
        }

        private int getParity() {
            return this.parity;
        }

        @Override
        public boolean selects(@NotNull TriggerContext context, @NotNull Player player) {
            return player.getIndex() % 2 == this.parity;
        }
    }

    /**
     * A game's own condition: a switch of the game's own state.
     */
    private static final class SwitchCondition implements TriggerCondition {
        private final int switchIndex;

        private SwitchCondition(int switchIndex) {
            this.switchIndex = switchIndex;
        }

        private int getSwitchIndex() {
            return this.switchIndex;
        }

        @Override
        public boolean test(@NotNull TriggerContext context) {
            return false;
        }
    }

    private final @NotNull ContentRegistry schema;

    private final @NotNull RectangleRegion ford;
    private final @NotNull TriggerVariable wave;
    private final @NotNull TriggerVariable kills;
    private final @NotNull MapDataView map;

    JsonTriggerTypesTest() {
        this.schema = new SkirmishScenario().createSchema();

        this.ford  = new RectangleRegion("ford", 0, 0, 63, 63);
        this.wave  = new TriggerVariable("wave", TriggerVariableScope.GAME, 0);
        this.kills = new TriggerVariable("kills", TriggerVariableScope.PLAYER, 0);
        this.map   = new MapModel.Builder("test", SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES))
                .set(StandardMapData.KEY, new StandardMapData("meadow", List.of(this.ford), List.of(this.wave, this.kills), List.of()))
                .set(SWITCH_KEY, SWITCH);
    }

    @Test
    void standard_types_build_the_engine_objects_with_their_fields() throws IOException {
        JsonConditionReader count = JsonTriggerTypes.STANDARD.findCondition("unit-count");
        JsonActionReader relation = JsonTriggerTypes.STANDARD.findAction("set-relation");

        Assertions.assertNotNull(count);
        Assertions.assertNotNull(relation);

        UnitCountCondition condition = (UnitCountCondition) count.read(this.createFields("{\"type\": \"unit-count\", \"player\": 1, " +
                                                                                         "\"unitType\": \"test:spearman\", \"location\": \"ford\", " +
                                                                                         "\"comparison\": \"at-most\", \"amount\": 2}"));
        SetRelationAction action = (SetRelationAction) relation.read(this.createFields("{\"type\": \"set-relation\", \"otherPlayer\": 1, " +
                                                                                       "\"relation\": \"ally\"}"));

        Assertions.assertSame(this.ford, condition.getUnits().getRegion());
        Assertions.assertSame(this.schema.getTypes(UnitType.KIND).get(ContentId.of("test", "spearman")), condition.getUnits().getUnitType());
        Assertions.assertSame(Comparison.AT_MOST, condition.getComparison());
        Assertions.assertEquals(2, condition.getAmount());
        Assertions.assertSame(PlayerSelector.CURRENT, action.getPlayer());
        Assertions.assertSame(PlayerRelation.ALLY, action.getRelation());
        Assertions.assertThrows(IOException.class, () -> count.read(this.createFields("{\"type\": \"unit-count\", \"location\": \"nowhere\"}")));
    }

    @Test
    void a_game_adds_its_own_condition_type_by_name() throws IOException {
        JsonTriggerTypes types = JsonTriggerTypes.createStandardBuilder()
                                                 .addCondition("switch", fields -> new SwitchCondition(fields.getInt("switch", 0)),
                                                               JsonTriggerTypesTest::writeSwitch)
                                                 .build();
        JsonConditionReader reader = types.findCondition("switch");
        JsonConditionWriter writer = types.findConditionWriter("switch");

        Assertions.assertNull(JsonTriggerTypes.STANDARD.findCondition("switch"));
        Assertions.assertNotNull(reader);
        Assertions.assertNotNull(writer);
        Assertions.assertNotNull(types.findCondition("unit-count"), "the standard types stay");
        Assertions.assertEquals("switch", List.copyOf(types.getConditionNames()).getLast());

        SwitchCondition condition = (SwitchCondition) reader.read(this.createFields("{\"type\": \"switch\", \"switch\": 3}"));
        JsonTriggerFieldWriter fields = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);

        Assertions.assertEquals(SWITCH, condition.getSwitchIndex());
        Assertions.assertTrue(writer.write(condition, fields));
        Assertions.assertEquals(Map.of("type", "switch", "switch", SWITCH), fields.toTypedObject("switch"));
        Assertions.assertFalse(types.findConditionWriter("always").write(condition, fields));
    }

    @Test
    void standard_writers_write_the_fields_their_readers_read() throws IOException {
        JsonConditionWriter count = JsonTriggerTypes.STANDARD.findConditionWriter("unit-count");
        JsonActionWriter relation = JsonTriggerTypes.STANDARD.findActionWriter("set-relation");
        JsonTriggerFieldWriter countFields = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);
        JsonTriggerFieldWriter relationFields = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);
        UnitType spearman = this.schema.getTypes(UnitType.KIND).get(ContentId.of("test", "spearman"));

        Assertions.assertNotNull(count);
        Assertions.assertNotNull(relation);
        Assertions.assertTrue(count.write(new UnitCountCondition(new TriggerUnitFilter(PlayerSelector.ofSlot(1), spearman, null, this.ford),
                                                                 Comparison.AT_MOST, 2), countFields));
        Assertions.assertTrue(relation.write(new SetRelationAction(PlayerSelector.CURRENT, PlayerSelector.ofSlot(1), PlayerRelation.ALLY),
                                             relationFields));
        Assertions.assertEquals(Map.of("type", "unit-count", "player", 1, "unitType", "test:spearman", "location", "ford", "comparison", "at-most",
                                       "amount", 2),
                                countFields.toTypedObject("unit-count"));
        Assertions.assertEquals(Map.of("type", "set-relation", "player", "current", "otherPlayer", 1, "relation", "ally"),
                                relationFields.toTypedObject("set-relation"));

        RectangleRegion elsewhere = new RectangleRegion("ford", 0, 0, 1, 1);
        UnitCountCondition outside = new UnitCountCondition(new TriggerUnitFilter(PlayerSelector.CURRENT, null, null, elsewhere), Comparison.AT_LEAST, 1);

        Assertions.assertThrows(IOException.class, () -> count.write(outside, countFields));
        Assertions.assertFalse(count.write(ConstantCondition.ALWAYS, countFields));
    }

    @Test
    void players_are_read_and_written_as_a_slot_a_selector_name_or_a_selector_object() throws IOException {
        this.assertPlayer("1", 1, PlayerSelector.ofSlot(1).getClass());

        Assertions.assertSame(PlayerSelector.CURRENT, this.assertPlayer("\"current\"", "current", PlayerSelector.CURRENT.getClass()));
        Assertions.assertSame(PlayerSelector.ALL, this.assertPlayer("\"all\"", "all", PlayerSelector.ALL.getClass()));
        Assertions.assertSame(PlayerSelector.ALLIES, this.assertPlayer("\"allies\"", "allies", PlayerSelector.ALLIES.getClass()));
        Assertions.assertSame(PlayerSelector.ENEMIES, this.assertPlayer("\"enemies\"", "enemies", PlayerSelector.ENEMIES.getClass()));
        Assertions.assertSame(PlayerSelector.NEUTRAL, this.assertPlayer("{\"type\": \"neutral\"}", "neutral", PlayerSelector.NEUTRAL.getClass()));

        PlayerSelector team = this.assertPlayer("{\"type\": \"team\", \"team\": 2}", Map.of("type", "team", "team", 2), TeamPlayerSelector.class);

        Assertions.assertEquals(Team.of(2), ((TeamPlayerSelector) team).getTeam());

        this.assertBrokenPlayer("-1", "invalid player slot");
        this.assertBrokenPlayer("\"everyone\"", "unknown player selector type everyone");
        this.assertBrokenPlayer("\"team\"", "test.player.team");
        this.assertBrokenPlayer("{\"type\": \"team\", \"team\": -1}", "test.player.team: invalid team");
        this.assertBrokenPlayer("{\"type\": \"team\", \"team\": 1, \"name\": \"red\"}", "test.player.name: unknown field");
    }

    @Test
    void types_without_engine_conditions_and_actions_have_the_engine_player_selectors() throws IOException {
        JsonTriggerTypes types = new JsonTriggerTypes.Builder().build();
        JsonTriggerFieldWriter fields = new JsonTriggerFieldWriter("test", types, this.map);

        fields.setPlayer("player", this.createFields("{}", types).getPlayer("player"));

        Assertions.assertEquals(Map.of("type", "test", "player", "current"), fields.toTypedObject("test"));
        Assertions.assertEquals(JsonTriggerTypes.STANDARD.getPlayerSelectorNames(), types.getPlayerSelectorNames());
        Assertions.assertNull(types.findCondition("always"));
        Assertions.assertNull(types.findAction("victory"));
    }

    @Test
    void a_game_adds_its_own_player_selector_type_by_name() throws IOException {
        JsonTriggerTypes types = JsonTriggerTypes.createStandardBuilder()
                                                 .addPlayerSelector("parity", fields -> new ParitySelector(fields.getInt("parity", 0)),
                                                                    JsonTriggerTypesTest::writeParity)
                                                 .build();
        JsonTriggerFieldWriter fields = new JsonTriggerFieldWriter("test", types, this.map);
        JsonTriggerFieldWriter standard = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);
        PlayerSelector odd = this.createFields("{\"player\": {\"type\": \"parity\", \"parity\": 1}}", types).getPlayer("player");

        fields.setPlayer("player", odd);

        Assertions.assertEquals(1, Assertions.assertInstanceOf(ParitySelector.class, odd).getParity());
        Assertions.assertEquals(Map.of("type", "test", "player", Map.of("type", "parity", "parity", 1)), fields.toTypedObject("test"));
        Assertions.assertEquals("parity", List.copyOf(types.getPlayerSelectorNames()).getLast());
        Assertions.assertNull(JsonTriggerTypes.STANDARD.findPlayerSelector("parity"));
        Assertions.assertThrows(IOException.class, () -> standard.setPlayer("player", odd));
    }

    @Test
    void variables_are_read_and_written_by_their_name_in_the_map_with_players_when_each_player_has_one() throws IOException {
        JsonConditionReader reader = JsonTriggerTypes.STANDARD.findCondition("variable");
        JsonConditionWriter writer = JsonTriggerTypes.STANDARD.findConditionWriter("variable");
        JsonTriggerFieldWriter waveFields = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);
        JsonTriggerFieldWriter killsFields = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);

        Assertions.assertNotNull(reader);
        Assertions.assertNotNull(writer);

        VariableCondition waveCondition = (VariableCondition) reader.read(this.createFields("{\"variable\": \"wave\", \"amount\": 3}"));
        VariableCondition killsCondition = (VariableCondition) reader.read(this.createFields("{\"variable\": \"kills\", \"player\": \"all\"}"));

        Assertions.assertSame(this.wave, waveCondition.getVariable());
        Assertions.assertSame(this.kills, killsCondition.getVariable());
        Assertions.assertSame(PlayerSelector.ALL, killsCondition.getPlayer());
        Assertions.assertTrue(writer.write(waveCondition, waveFields));
        Assertions.assertTrue(writer.write(killsCondition, killsFields));
        Assertions.assertEquals(Map.of("type", "variable", "variable", "wave", "comparison", "at-least", "amount", 3),
                                waveFields.toTypedObject("variable"));
        Assertions.assertEquals(Map.of("type", "variable", "variable", "kills", "player", "all", "comparison", "at-least", "amount", 0),
                                killsFields.toTypedObject("variable"));

        TriggerVariable foreign = new TriggerVariable("wave", TriggerVariableScope.GAME, 0);

        Assertions.assertThrows(IOException.class, () -> reader.read(this.createFields("{\"variable\": \"score\"}")));
        Assertions.assertThrows(IOException.class, () -> waveFields.setVariable("variable", foreign));
    }

    @Test
    void trigger_types_read_the_data_of_the_map_extensions() throws IOException {
        JsonTriggerFields fields = this.createFields("{}");
        JsonTriggerFieldWriter writer = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);
        MapDataKey<Integer> missing = MapDataKey.of("test:missing", Integer.class);

        Assertions.assertEquals(SWITCH, fields.requireMapData(SWITCH_KEY));
        Assertions.assertEquals(SWITCH, writer.requireMapData(SWITCH_KEY));
        Assertions.assertNull(fields.findMapData(missing));
        Assertions.assertNull(writer.findMapData(missing));
        Assertions.assertThrows(IOException.class, () -> fields.requireMapData(missing));
        Assertions.assertThrows(IOException.class, () -> writer.requireMapData(missing));
    }

    /**
     * Asserts that a player operand reads as a selector of a class that is written as the given value.
     */
    private @NotNull PlayerSelector assertPlayer(@NotNull String json, @NotNull Object written, @NotNull Class<?> type) throws IOException {
        PlayerSelector player = this.createFields("{\"player\": " + json + "}").getPlayer("player");
        JsonTriggerFieldWriter fields = new JsonTriggerFieldWriter("test", JsonTriggerTypes.STANDARD, this.map);

        fields.setPlayer("player", player);

        Assertions.assertSame(type, player.getClass());
        Assertions.assertEquals(Map.of("type", "test", "player", written), fields.toTypedObject("test"));

        return player;
    }

    private void assertBrokenPlayer(@NotNull String json, @NotNull String message) {
        IOException exception = Assertions.assertThrows(IOException.class,
                                                        () -> this.createFields("{\"player\": " + json + "}").getPlayer("player"));

        Assertions.assertTrue(exception.getMessage().contains(message), exception.getMessage());
    }

    private static boolean writeParity(@NotNull PlayerSelector player, @NotNull JsonTriggerFieldWriter fields) {
        if (!(player instanceof ParitySelector selector)) {
            return false;
        }

        fields.setInt("parity", selector.getParity());

        return true;
    }

    private static boolean writeSwitch(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) {
        if (!(condition instanceof SwitchCondition switchCondition)) {
            return false;
        }

        fields.setInt("switch", switchCondition.getSwitchIndex());

        return true;
    }

    private @NotNull JsonTriggerFields createFields(@NotNull String json) throws IOException {
        return this.createFields(json, JsonTriggerTypes.STANDARD);
    }

    private @NotNull JsonTriggerFields createFields(@NotNull String json, @NotNull JsonTriggerTypes triggerTypes) throws IOException {
        JsonObjectReader object = JsonObjectReader.parse(json.getBytes(StandardCharsets.UTF_8), "test");
        PropertyReadContext types = new PropertyReadContext() {
            @Override
            public <T extends ContentType> @NotNull T resolve(@NotNull ContentKind<T> kind, @NotNull String text, @NotNull String location) {
                return JsonTriggerTypesTest.this.schema.getTypes(kind).get(ContentId.parse(text));
            }
        };

        return new JsonTriggerFields(object, types, triggerTypes, this.map);
    }
}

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
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.action.SetRelationAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Tests that the trigger types of the engine map format build the engine condition and action objects with their fields, and that a game adds a
 * condition type of its own by name.
 */
final class JsonTriggerTypesTest {
    private static final int SWITCH = 3;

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

    JsonTriggerTypesTest() {
        this.schema = new SkirmishScenario().createSchema();
        this.ford   = new RectangleRegion("ford", 0, 0, 63, 63);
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
        Assertions.assertTrue(action.getPlayer().isCurrent());
        Assertions.assertSame(PlayerRelation.ALLY, action.getRelation());
        Assertions.assertThrows(IOException.class, () -> count.read(this.createFields("{\"type\": \"unit-count\", \"location\": \"nowhere\"}")));
    }

    @Test
    void a_game_adds_its_own_condition_type_by_name() throws IOException {
        JsonTriggerTypes types = JsonTriggerTypes.createStandardBuilder()
                                                 .addCondition("switch", fields -> new SwitchCondition(fields.getInt("switch", 0)))
                                                 .build();
        JsonConditionReader reader = types.findCondition("switch");

        Assertions.assertNull(JsonTriggerTypes.STANDARD.findCondition("switch"));
        Assertions.assertNotNull(reader);
        Assertions.assertNotNull(types.findCondition("unit-count"), "the standard types stay");

        SwitchCondition condition = (SwitchCondition) reader.read(this.createFields("{\"type\": \"switch\", \"switch\": 3}"));

        Assertions.assertEquals(SWITCH, condition.getSwitchIndex());
    }

    private @NotNull JsonTriggerFields createFields(@NotNull String json) throws IOException {
        JsonObjectReader object = JsonObjectReader.parse(json.getBytes(StandardCharsets.UTF_8), "test");
        PropertyReadContext types = new PropertyReadContext() {
            @Override
            public <T extends ContentType> @NotNull T resolve(@NotNull ContentKind<T> kind, @NotNull String text, @NotNull String location) {
                return JsonTriggerTypesTest.this.schema.getTypes(kind).get(ContentId.parse(text));
            }
        };

        return new JsonTriggerFields(object, types, List.of(this.ford));
    }
}

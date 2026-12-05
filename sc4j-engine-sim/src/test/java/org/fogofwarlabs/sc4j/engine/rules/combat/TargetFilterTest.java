package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.state.snapshot.ValueCodecScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;

/**
 * Tests the selection of a {@link TargetFilter} resolved against a content: the movement layers, the required tags and the excluded tags of the
 * target types; and the state snapshot form of a filter.
 */
final class TargetFilterTest {
    /**
     * The number of type sets a filter writes in front of its relations: the layers, the required, any and excluded tags.
     */
    private static final int TYPE_SET_COUNT = 4;

    private final @NotNull UnitTag heavy;

    private final @NotNull UnitType tank;
    private final @NotNull UnitType jet;
    private final @NotNull UnitType wall;

    private final @NotNull ContentDefinition definition;
    private final @NotNull TypeTable<UnitType> units;

    TargetFilterTest() {
        ContentRegistry registry = new ContentRegistry();

        this.heavy = registry.register(new UnitTag(ContentId.of("test", "heavy")));

        this.tank = registry.register(new UnitType(ContentId.of("test", "tank")),
                                      new TypeDefinition.Builder<>(UnitType.KIND).add(UnitProperties.TAGS, this.heavy).build());
        this.jet  = registry.register(new UnitType(ContentId.of("test", "jet")),
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOVEMENT_LAYER, MovementLayer.AIR)
                                                                                 .add(UnitProperties.TAGS, this.heavy)
                                                                                 .build());
        this.wall = registry.register(new UnitType(ContentId.of("test", "wall")),
                                      new TypeDefinition.Builder<>(UnitType.KIND).add(UnitProperties.TAGS, UnitTag.STRUCTURE).build());

        this.definition = registry.build();
        this.units      = GameContent.create(this.definition, 1).getTable(UnitType.KIND);
    }

    @Test
    void resolved_filters_select_by_layer_required_tags_and_excluded_tags() {
        TargetFilter ground = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();
        TargetFilter heavyOnly = new TargetFilter.Builder().requireTag(this.heavy).build();
        TargetFilter noStructures = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).excludeTag(UnitTag.STRUCTURE).build();

        Assertions.assertEquals(Set.of(MovementLayer.GROUND), ground.getLayers());
        Assertions.assertTrue(this.matches(TargetFilter.ANY, this.tank));
        Assertions.assertTrue(this.matches(TargetFilter.ANY, this.jet));
        Assertions.assertTrue(this.matches(TargetFilter.ANY, this.wall));
        Assertions.assertTrue(this.matches(ground, this.tank));
        Assertions.assertFalse(this.matches(ground, this.jet));
        Assertions.assertTrue(this.matches(ground, this.wall));
        Assertions.assertTrue(this.matches(heavyOnly, this.tank));
        Assertions.assertTrue(this.matches(heavyOnly, this.jet));
        Assertions.assertFalse(this.matches(heavyOnly, this.wall));
        Assertions.assertTrue(this.matches(noStructures, this.tank));
        Assertions.assertFalse(this.matches(noStructures, this.jet));
        Assertions.assertFalse(this.matches(noStructures, this.wall));
    }

    @Test
    void resolve_should_reject_a_layer_the_content_does_not_have() {
        TargetFilter water = new TargetFilter.Builder().addLayer(new MovementLayer(ContentId.of("test", "water"))).build();

        Assertions.assertThrows(IllegalArgumentException.class, () -> water.resolve(this.definition));
    }

    @Test
    void codec_reads_back_the_written_filter() throws IOException {
        TargetFilter filter = new TargetFilter.Builder().addLayer(MovementLayer.GROUND)
                                                        .requireTag(this.heavy)
                                                        .requireAnyTag(UnitTag.WORKER)
                                                        .requireAnyTag(UnitTag.DETECTOR)
                                                        .excludeTag(UnitTag.STRUCTURE)
                                                        .addRelation(TargetRelation.ENEMY)
                                                        .addRelation(TargetRelation.NEUTRAL)
                                                        .setPositionTarget(true)
                                                        .build();
        TargetFilter read = ValueCodecScenario.roundTrip(TargetFilter.CODEC, this.definition, filter);

        Assertions.assertEquals(filter.getLayers(), read.getLayers());
        Assertions.assertEquals(filter.getRequiredTags(), read.getRequiredTags());
        Assertions.assertEquals(filter.getAnyTags(), read.getAnyTags());
        Assertions.assertEquals(filter.getExcludedTags(), read.getExcludedTags());
        Assertions.assertEquals(filter.getRelations(), read.getRelations());
        Assertions.assertTrue(read.isPositionTarget());
    }

    @Test
    void codec_refuses_a_type_or_relation_count_that_the_unread_bytes_do_not_hold() {
        Assertions.assertThrows(IOException.class,
                                () -> ValueCodecScenario.read(TargetFilter.CODEC, this.definition, writer -> writer.writeInt(Integer.MAX_VALUE)));
        Assertions.assertThrows(IOException.class, () -> ValueCodecScenario.read(TargetFilter.CODEC, this.definition, writer -> writer.writeInt(-1)));
        Assertions.assertThrows(IOException.class, () -> ValueCodecScenario.read(TargetFilter.CODEC, this.definition, writer -> {
            for (int set = 0; set < TYPE_SET_COUNT; set++) {
                writer.writeInt(0);
            }

            writer.writeInt(-1);
            writer.writeBoolean(false);
        }));
    }

    private boolean matches(@NotNull TargetFilter filter, @NotNull UnitType type) {
        int row = this.units.indexOf(type);
        IntColumn layers = this.units.getColumn(UnitProperties.MOVEMENT_LAYER);

        return filter.resolve(this.definition).matches(layers.get(row), this.units.getColumn(UnitProperties.TAGS), row);
    }
}

package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.state.snapshot.ValueCodecScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Tests the cost per level of a {@link LevelCost}: one curve per resource kind, nothing of a kind without a curve, the data file form and the
 * state snapshot form of a cost.
 */
final class LevelCostTest {
    private static final @NotNull ResourceKind GOLD = new ResourceKind(ContentId.of("test", "gold"));
    private static final @NotNull ResourceKind WOOD = new ResourceKind(ContentId.of("test", "wood"));
    private static final @NotNull ResourceKind STONE = new ResourceKind(ContentId.of("test", "stone"));

    @Test
    void get_amount_should_read_the_curve_of_the_kind_at_the_level() {
        LevelCost cost = new LevelCost.Builder().set(GOLD, LevelCurve.linear(100, 50)).set(WOOD, LevelCurve.table(20, 40)).build();

        Assertions.assertEquals(2, cost.getCount());
        Assertions.assertSame(GOLD, cost.getKind(0));
        Assertions.assertEquals(100, cost.getAmount(GOLD, 1));
        Assertions.assertEquals(200, cost.getAmount(GOLD, 3));
        Assertions.assertEquals(40, cost.getAmount(WOOD, 2));
        Assertions.assertEquals(0, cost.getAmount(STONE, 2));
        Assertions.assertEquals(0, LevelCost.NONE.getAmount(GOLD, 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new LevelCost.Builder().set(GOLD, LevelCurve.ZERO).set(GOLD, LevelCurve.ZERO));
    }

    @Test
    void read_json_should_reject_a_resource_kind_named_twice() throws IOException {
        ContentRegistry content = new ContentRegistry();

        content.register(GOLD);

        PropertyReadContext context = new PropertyReadContext() {
            @Override
            public <T extends ContentType> @NotNull T resolve(@NotNull ContentKind<T> kind, @NotNull String text, @NotNull String location) {
                return content.getTypes(kind).get(ContentId.parse(text, "test"));
            }
        };
        Object single = JsonReader.parse("{\"gold\": 100}".getBytes(StandardCharsets.UTF_8));
        Object twice = JsonReader.parse("{\"gold\": 100, \"test:gold\": 50}".getBytes(StandardCharsets.UTF_8));

        Assertions.assertNotNull(single);
        Assertions.assertNotNull(twice);
        Assertions.assertEquals(100, LevelCost.readJson(single, "cost", context).getAmount(GOLD, 1));
        Assertions.assertThrows(IOException.class, () -> LevelCost.readJson(twice, "cost", context));
    }

    @Test
    void codec_reads_back_the_curve_of_every_written_kind() throws IOException {
        ContentRegistry content = new ContentRegistry();

        content.register(GOLD);
        content.register(WOOD);

        LevelCost cost = new LevelCost.Builder().set(GOLD, LevelCurve.linear(100, 50)).set(WOOD, LevelCurve.table(20, 40)).build();
        LevelCost read = ValueCodecScenario.roundTrip(LevelCost.CODEC, content, cost);

        Assertions.assertEquals(2, read.getCount());
        Assertions.assertSame(WOOD, read.getKind(1));
        Assertions.assertEquals(200, read.getAmount(GOLD, 3));
        Assertions.assertEquals(40, read.getAmount(WOOD, 4));
    }

    @Test
    void codec_refuses_an_entry_count_that_the_unread_bytes_do_not_hold() {
        ContentRegistry content = new ContentRegistry();

        Assertions.assertThrows(IOException.class,
                                () -> ValueCodecScenario.read(LevelCost.CODEC, content, writer -> writer.writeInt(Integer.MAX_VALUE)));
        Assertions.assertThrows(IOException.class, () -> ValueCodecScenario.read(LevelCost.CODEC, content, writer -> writer.writeInt(-1)));
    }
}

package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Tests the data file form of the transformations of a unit type: objects of a target, an optional time and an optional cost.
 */
final class TransformationTest {
    private static final @NotNull ResourceKind ORE = new ResourceKind(ContentId.of("test", "ore"));
    private static final @NotNull UnitType TOWER = new UnitType(ContentId.of("test", "tower"));

    private static final int TIME = 120;
    private static final int COST = 50;

    @Test
    void read_list_should_read_targets_times_and_costs_and_reject_unknown_fields() throws IOException {
        ContentRegistry content = new ContentRegistry();

        content.register(ORE);
        content.register(TOWER);

        PropertyReadContext context = new PropertyReadContext() {
            @Override
            public <T extends ContentType> @NotNull T resolve(@NotNull ContentKind<T> kind, @NotNull String text, @NotNull String location) {
                return content.getTypes(kind).get(ContentId.parse(text, "test"));
            }
        };
        String json = "[{\"target\": \"tower\", \"time\": 120, \"cost\": {\"ore\": 50}}, {\"target\": \"tower\"}]";
        Object value = JsonReader.parse(json.getBytes(StandardCharsets.UTF_8));
        Object unknown = JsonReader.parse("[{\"target\": \"tower\", \"speed\": 2}]".getBytes(StandardCharsets.UTF_8));
        Object negative = JsonReader.parse("[{\"target\": \"tower\", \"time\": -1}]".getBytes(StandardCharsets.UTF_8));

        Assertions.assertNotNull(value);
        Assertions.assertNotNull(unknown);
        Assertions.assertNotNull(negative);

        List<Transformation> transformations = Transformation.readList(value, "transformations", context);

        Assertions.assertEquals(2, transformations.size());
        Assertions.assertSame(TOWER, transformations.get(0).getTarget());
        Assertions.assertEquals(TIME, transformations.get(0).getTime());
        Assertions.assertEquals(COST, transformations.get(0).getCost().getAmount(ORE));
        Assertions.assertEquals(0, transformations.get(1).getTime());
        Assertions.assertSame(ResourceCost.NONE, transformations.get(1).getCost());
        Assertions.assertThrows(IOException.class, () -> Transformation.readList(unknown, "transformations", context));
        Assertions.assertThrows(IOException.class, () -> Transformation.readList(negative, "transformations", context));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Transformation.of(TOWER, -1, ResourceCost.NONE));
    }
}

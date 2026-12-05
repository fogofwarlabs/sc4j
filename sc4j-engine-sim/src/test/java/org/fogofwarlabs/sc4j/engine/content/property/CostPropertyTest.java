package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Tests the data file form of a {@link CostProperty}: an object from resource kind ids to amounts.
 */
final class CostPropertyTest {
    private static final @NotNull ResourceKind GOLD = new ResourceKind(ContentId.of("test", "gold"));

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
        CostProperty property = new CostProperty("cost");
        Object single = JsonReader.parse("{\"gold\": 100}".getBytes(StandardCharsets.UTF_8));
        Object twice = JsonReader.parse("{\"gold\": 100, \"test:gold\": 50}".getBytes(StandardCharsets.UTF_8));

        Assertions.assertNotNull(single);
        Assertions.assertNotNull(twice);
        Assertions.assertEquals(100, property.readJson(single, "cost", context).getAmount(GOLD));
        Assertions.assertThrows(IOException.class, () -> property.readJson(twice, "cost", context));
    }
}

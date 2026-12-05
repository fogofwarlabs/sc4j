package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Tests the data file form of an {@link AmountsProperty}: an object from content ids to amounts.
 */
final class AmountsPropertyTest {
    private static final @NotNull CapacityKind SUPPLY = new CapacityKind(ContentId.of("test", "supply"));

    @Test
    void read_json_should_reject_a_type_named_twice() throws IOException {
        ContentRegistry content = new ContentRegistry();

        content.register(SUPPLY);

        PropertyReadContext context = new PropertyReadContext() {
            @Override
            public <T extends ContentType> @NotNull T resolve(@NotNull ContentKind<T> kind, @NotNull String text, @NotNull String location) {
                return content.getTypes(kind).get(ContentId.parse(text, "test"));
            }
        };
        AmountsProperty<CapacityKind> property = new AmountsProperty<>("capacityProvided", CapacityKind.KIND);
        Object single = JsonReader.parse("{\"supply\": 8}".getBytes(StandardCharsets.UTF_8));
        Object twice = JsonReader.parse("{\"supply\": 8, \"test:supply\": 4}".getBytes(StandardCharsets.UTF_8));

        Assertions.assertNotNull(single);
        Assertions.assertNotNull(twice);
        Assertions.assertEquals(8, property.readJson(single, "capacityProvided", context).getAmount(SUPPLY));
        Assertions.assertThrows(IOException.class, () -> property.readJson(twice, "capacityProvided", context));
    }
}

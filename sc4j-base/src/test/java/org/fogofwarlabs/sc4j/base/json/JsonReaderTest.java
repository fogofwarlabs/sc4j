package org.fogofwarlabs.sc4j.base.json;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Verifies that {@link JsonReader} reads JSON values from an array or a buffer and rejects malformed input.
 */
final class JsonReaderTest {
    private static final @NotNull String DOCUMENT = "{\"name\": \"été\", \"values\": [false, 3e2]}";
    private static final @NotNull String BYTE_ORDER_MARK = "\uFEFF";
    private static final @NotNull String BEFORE_BUFFER = "[]";
    private static final @NotNull String AFTER_BUFFER = "] ";

    @Test
    void parse_should_read_json_values_and_reject_malformed_input() throws IOException {
        Object value = JsonReader.parse("{\"a\": [1, -2.5, true, null, \"x\\u0041\\n\"], \"b\": {}}".getBytes(StandardCharsets.UTF_8));
        Map<?, ?> object = Assertions.assertInstanceOf(Map.class, value);
        List<?> array = Assertions.assertInstanceOf(List.class, object.get("a"));

        Assertions.assertEquals(1L, array.get(0));
        Assertions.assertEquals(-2.5, array.get(1));
        Assertions.assertEquals(Boolean.TRUE, array.get(2));
        Assertions.assertNull(array.get(3));
        Assertions.assertEquals("xA\n", array.get(4));
        Assertions.assertThrows(IOException.class, () -> JsonReader.parse("[1,".getBytes(StandardCharsets.UTF_8)));
        Assertions.assertThrows(IOException.class, () -> JsonReader.parse("{} x".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void parse_should_read_the_remaining_bytes_of_a_buffer_and_leave_the_buffer_as_it_is() throws IOException {
        byte[] contents = (BEFORE_BUFFER + BYTE_ORDER_MARK + DOCUMENT + AFTER_BUFFER).getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.wrap(contents).asReadOnlyBuffer();
        int limit = contents.length - AFTER_BUFFER.length();

        buffer.position(BEFORE_BUFFER.length());
        buffer.limit(limit);

        Map<?, ?> object = Assertions.assertInstanceOf(Map.class, JsonReader.parse(buffer));

        Assertions.assertEquals("été", object.get("name"));
        Assertions.assertEquals(List.of(false, 300.0), object.get("values"));
        Assertions.assertEquals(JsonReader.parse(DOCUMENT.getBytes(StandardCharsets.UTF_8)), object);
        Assertions.assertEquals(BEFORE_BUFFER.length(), buffer.position());
        Assertions.assertEquals(limit, buffer.limit());
        Assertions.assertThrows(IOException.class, () -> JsonReader.parse(ByteBuffer.wrap(contents)), "the whole array holds two values");
        Assertions.assertThrows(IOException.class, () -> JsonReader.parse(ByteBuffer.wrap("tru".getBytes(StandardCharsets.UTF_8))));
    }
}

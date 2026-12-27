package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the bytes of plain values: the values they give back and the refusal of bytes that are not one plain value.
 */
final class ScriptPlainValueUtilsTest {
    private static @NotNull Object nestLists(int depth) {
        Object value = 0;

        for (int index = 0; index < depth; index++) {
            value = List.of(value);
        }

        return value;
    }


    @Test
    void decode_should_return_the_encoded_value() {
        Map<String, Object> object = new LinkedHashMap<>();

        object.put("b", 1);
        object.put("a", List.of(ScriptNull.INSTANCE, true, -0.0, 2.5, "t\u00e9xt"));

        Object decoded = ScriptPlainValueUtils.decode(ScriptPlainValueUtils.encode(object));

        Assertions.assertEquals(object, decoded);
        Assertions.assertEquals(List.of("b", "a"), List.copyOf(((Map<?, ?>) decoded).keySet()));
        Assertions.assertSame(ScriptNull.INSTANCE, ScriptPlainValueUtils.decode(ScriptPlainValueUtils.encode(ScriptNull.INSTANCE)));
        Assertions.assertEquals(7, ScriptPlainValueUtils.decode(ScriptPlainValueUtils.encode(7.0)));
        Assertions.assertEquals(nestLists(ScriptPlainValueUtils.MAXIMUM_DEPTH),
                                ScriptPlainValueUtils.decode(ScriptPlainValueUtils.encode(nestLists(ScriptPlainValueUtils.MAXIMUM_DEPTH))));
    }

    @Test
    void decode_should_refuse_bytes_that_are_not_one_plain_value() {
        byte[] value = ScriptPlainValueUtils.encode(List.of("text", 1));

        Assertions.assertThrows(IllegalStateException.class, () -> ScriptPlainValueUtils.decode(new byte[0]));
        Assertions.assertThrows(IllegalStateException.class, () -> ScriptPlainValueUtils.decode(new byte[]{-1}));
        Assertions.assertThrows(IllegalStateException.class, () -> ScriptPlainValueUtils.decode(Arrays.copyOf(value, value.length - 1)));
        Assertions.assertThrows(IllegalStateException.class, () -> ScriptPlainValueUtils.decode(Arrays.copyOf(value, value.length + 1)));
    }

    @Test
    void encode_should_refuse_values_that_are_no_plain_values() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ScriptPlainValueUtils.encode(new Object()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ScriptPlainValueUtils.encode(Map.of(1, "one")));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ScriptPlainValueUtils.encode(nestLists(ScriptPlainValueUtils.MAXIMUM_DEPTH + 1)));
    }
}

package org.fogofwarlabs.sc4j.engine.resource;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;

/**
 * Tests the missing resource failure: it names the type and the key, and it refuses serialization.
 */
final class ResourceNotFoundExceptionTest {
    @Test
    void create_should_name_type_and_key() {
        ResourceNotFoundException exception = ResourceNotFoundException.create(ResourceTypes.SOUND, ResourceKey.of("click"));

        Assertions.assertSame(ResourceTypes.SOUND, exception.getType());
        Assertions.assertEquals(ResourceKey.of("click"), exception.getKey());
        Assertions.assertTrue(exception.getMessage().contains("click"));
    }

    @Test
    void write_object_should_throw_not_serializable_exception() throws IOException {
        ResourceNotFoundException exception = ResourceNotFoundException.create(ResourceTypes.SOUND, ResourceKey.of("click"));

        try (ObjectOutputStream output = new ObjectOutputStream(new ByteArrayOutputStream())) {
            Assertions.assertThrows(NotSerializableException.class, () -> output.writeObject(exception));
        }
    }
}

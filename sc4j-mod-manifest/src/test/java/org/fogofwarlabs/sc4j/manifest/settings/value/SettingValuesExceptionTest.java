package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;

/**
 * Tests that the failure of unusable saved setting values refuses serialization.
 */
final class SettingValuesExceptionTest {
    @Test
    void write_object_should_throw_not_serializable_exception() throws IOException {
        ValidationResult result = new ValidationResult.Builder().add(ProblemCode.VALUE_REQUIRED, "volume", "The setting has no value.").build();
        SettingValuesException exception = new SettingValuesException(result);

        try (ObjectOutputStream output = new ObjectOutputStream(new ByteArrayOutputStream())) {
            Assertions.assertThrows(NotSerializableException.class, () -> output.writeObject(exception));
        }
    }
}

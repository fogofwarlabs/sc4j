package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.io.Serial;

/**
 * Signals that saved setting values cannot be used: the settings value file is broken, or a value is missing or fails
 * its setting's checks. The problems say which keys and why.
 * <p>
 * The exception is not serializable: writing it to an object stream throws {@link NotSerializableException}.
 */
public final class SettingValuesException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;

    private final transient @NotNull ValidationResult result;

    /**
     * Creates a {@link SettingValuesException} instance.
     *
     * @param result the problems, at least one
     */
    public SettingValuesException(@NotNull ValidationResult result) {
        super(result.describe());

        this.result = result;
    }

    /**
     * @return the problems
     */
    public @NotNull ValidationResult getResult() {
        return this.result;
    }

    @Serial
    private void writeObject(@NotNull ObjectOutputStream output) throws IOException {
        throw new NotSerializableException(SettingValuesException.class.getName());
    }
}

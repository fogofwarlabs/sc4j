package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.io.Serial;

/**
 * Signals that a mod jar cannot be used: it cannot be opened, it has no manifest, the manifest is broken or invalid, or an
 * image it names is missing, too large or not a PNG file. The problems list every reason found. The engine API version check
 * ({@link ModManifest#checkEngine}) reports its problem as a result, not with this exception.
 * <p>
 * The exception is not serializable: writing it to an object stream throws {@link NotSerializableException}.
 */
public final class ManifestException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;

    private final transient @NotNull ValidationResult result;

    /**
     * Creates a {@link ManifestException} instance.
     *
     * @param result the problems, at least one
     */
    public ManifestException(@NotNull ValidationResult result) {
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
        throw new NotSerializableException(ManifestException.class.getName());
    }
}

package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads dialog files, raw files of a provider ({@code ResourceTypes.FILE}), into {@link DialogDefinition} instances.
 */
public interface DialogFormat {
    /**
     * @return the format name, for an explicit choice and for diagnostics
     */
    @NotNull String getName();

    /**
     * @return the name suffix of the format's files, for example {@code ".json"}
     */
    @NotNull String getFileSuffix();

    /**
     * Reads a dialog file.
     *
     * @param file  the dialog file
     * @param name  the dialog id, used as its name in diagnostics
     * @param kinds the control kinds the file may name
     * @return the dialog definition
     * @throws IOException if the file is not a dialog of the format, or names a kind or property the registry does not hold
     */
    @NotNull DialogDefinition read(@NotNull RawFile file, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException;
}

package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Turns a dialog file, a raw file of a provider ({@code ResourceTypes.FILE}), into a {@link DialogDefinition}: the extension point of dialog
 * files. The engine's JSON format is one ({@link JsonDialogFormat}); a game adds its own format, for example its native interface files with
 * their overlay rules, and registers it in a {@link DialogFormatRegistry}, which chooses a format by name or by the file's name suffix.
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
     * Reads a dialog file; control kinds named in the file resolve through a registry.
     *
     * @param file  the dialog file
     * @param name  the dialog's id, its name for diagnostics
     * @param kinds the control kinds the file may name
     * @return the dialog definition
     * @throws IOException if the file is not a dialog of the format, or names a kind or property the registry does not hold
     */
    @NotNull DialogDefinition read(@NotNull RawFile file, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException;
}

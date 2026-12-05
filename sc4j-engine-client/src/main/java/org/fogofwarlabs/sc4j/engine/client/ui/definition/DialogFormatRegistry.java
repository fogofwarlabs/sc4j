package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the dialog formats a game reads: the engine's JSON format ({@link #createStandard}) and the formats a game registers. A file goes to
 * the format whose file name suffix it ends with, the longest such suffix first (a game's {@code .ui.json} format before the engine's
 * {@code .json}), or to a format chosen by name ({@link #find}).
 */
public final class DialogFormatRegistry {
    /**
     * Creates a {@link DialogFormatRegistry} instance with the engine's JSON format ({@link JsonDialogFormat}).
     *
     * @return the created {@link DialogFormatRegistry} instance
     */
    public static @NotNull DialogFormatRegistry createStandard() {
        DialogFormatRegistry registry = new DialogFormatRegistry();

        registry.register(new JsonDialogFormat());

        return registry;
    }


    private final @NotNull List<@NotNull DialogFormat> formats;

    /**
     * Creates an empty {@link DialogFormatRegistry} instance.
     */
    public DialogFormatRegistry() {
        this.formats = new ArrayList<>();
    }

    /**
     * @return the registered formats in registration order, a copy
     */
    public @NotNull List<@NotNull DialogFormat> getFormats() {
        return List.copyOf(this.formats);
    }


    /**
     * Registers a format.
     *
     * @param format the format
     * @throws IllegalArgumentException if a format with its name is registered already
     */
    public void register(@NotNull DialogFormat format) {
        if (this.find(format.getName()) != null) {
            throw Exceptions.newIllegalArgumentException("A dialog format named {0} is registered already.", format.getName());
        }

        this.formats.add(format);
    }

    /**
     * Finds a format by its name.
     *
     * @param name the format name
     * @return the format, or {@code null} if none has the name
     */
    public @Nullable DialogFormat find(@NotNull String name) {
        for (DialogFormat format : this.formats) {
            if (format.getName().equals(name)) {
                return format;
            }
        }

        return null;
    }

    /**
     * Finds the format of a file by its name: the format with the longest file name suffix the name ends with.
     *
     * @param fileName the file name or location
     * @return the format, or {@code null} if no format's suffix fits
     */
    public @Nullable DialogFormat findForFile(@NotNull String fileName) {
        DialogFormat found = null;

        for (DialogFormat format : this.formats) {
            String suffix = format.getFileSuffix();

            if (fileName.endsWith(suffix) && (found == null || suffix.length() > found.getFileSuffix().length())) {
                found = format;
            }
        }

        return found;
    }

    /**
     * Reads a dialog file in the format its location's name suffix chooses ({@link #findForFile}).
     *
     * @param file  the dialog file
     * @param name  the dialog's id, its name for diagnostics
     * @param kinds the control kinds the file may name
     * @return the dialog definition
     * @throws IOException if no format reads the file, or the format fails to read it
     */
    public @NotNull DialogDefinition read(@NotNull RawFile file, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        DialogFormat format = this.findForFile(file.getLocation());

        if (format == null) {
            throw Exceptions.newIOException("{0}: no dialog format reads the file.", file.getLocation());
        }

        return format.read(file, name, kinds);
    }
}

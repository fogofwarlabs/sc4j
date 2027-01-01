package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * A test tool that reads the file its argument names and writes the text, or {@value #DENIED} if it may not read the file, into
 * {@value #TEXT_FILE}.
 */
public final class ReadTool implements ModTool {
    /**
     * The id of the tool in the test manifest.
     */
    public static final @NotNull String ID = "read";
    /**
     * The storage file written by the tool.
     */
    public static final @NotNull String TEXT_FILE = "text.txt";
    /**
     * What the tool writes for a file it may not read.
     */
    public static final @NotNull String DENIED = "denied";

    private static @NotNull String readText(@NotNull ProgramArguments arguments) throws IOException {
        try {
            return arguments.getFile(arguments.getTexts().getFirst()).readText();
        } catch (PermissionDeniedException exception) {
            return DENIED;
        }
    }


    /**
     * Creates a {@link ReadTool} instance.
     */
    public ReadTool() {
        // The test tool has no state.
    }

    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value, and changed settings are not saved.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return {@code 0}
     * @throws ModException if the file cannot be read or the text cannot be written
     */
    @Override
    public int run(@NotNull ModContext context) throws ModException {
        try {
            context.getFiles().getFile(TEXT_FILE).writeText(readText(context.getArguments()));
        } catch (IOException exception) {
            throw ModException.create(exception, "The text cannot be copied: {0}", exception.getMessage());
        }

        return 0;
    }
}

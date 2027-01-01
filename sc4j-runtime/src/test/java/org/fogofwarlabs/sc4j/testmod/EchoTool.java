package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * A test tool that writes its arguments into {@value #ARGUMENTS_FILE} and ends with their count as its status.
 */
public final class EchoTool implements ModTool {
    /**
     * The id of the tool in the test manifest.
     */
    public static final @NotNull String ID = "echo";
    /**
     * The storage file written by the tool.
     */
    public static final @NotNull String ARGUMENTS_FILE = "arguments.txt";

    /**
     * Creates an {@link EchoTool} instance.
     */
    public EchoTool() {
        // The test tool has no state.
    }

    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value, and changed settings are not saved.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return the number of arguments
     * @throws ModException if the file cannot be written
     */
    @Override
    public int run(@NotNull ModContext context) throws ModException {
        try {
            context.getFiles().getFile(ARGUMENTS_FILE).writeText(context.getArguments().toString());
        } catch (IOException exception) {
            throw ModException.create(exception, "The arguments cannot be written: {0}", exception.getMessage());
        }

        return context.getArguments().getTexts().size();
    }
}

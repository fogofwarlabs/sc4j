package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * A test tool that starts the runtime again with its arguments and ends with the exit status of that run.
 */
public final class RestartTool implements ModTool {
    /**
     * The id of the tool in the test manifest.
     */
    public static final @NotNull String ID = "restart";

    /**
     * Creates a {@link RestartTool} instance.
     */
    public RestartTool() {
        // The test tool has no state.
    }

    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value, and changed settings are not saved.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return the exit status of the started run
     * @throws ModException if the runtime cannot be started
     */
    @Override
    public int run(@NotNull ModContext context) throws ModException {
        try {
            return context.getRuntimeStarter().start(context.getArguments().getTexts()).waitFor();
        } catch (IOException | InterruptedException exception) {
            throw ModException.create(exception, "The runtime cannot be started again: {0}", exception.toString());
        }
    }
}

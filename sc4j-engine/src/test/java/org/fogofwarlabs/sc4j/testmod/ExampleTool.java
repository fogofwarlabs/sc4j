package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.jetbrains.annotations.NotNull;

/**
 * A minimal tool for the tests of tools in a mod jar; its package is outside the protected engine packages, so the mod class loader loads it from
 * the test jar.
 */
public final class ExampleTool implements ModTool {
    /**
     * Creates an {@link ExampleTool} instance.
     */
    public ExampleTool() {
        // The test tool has no state.
    }

    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value, and changed settings are not saved.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return the number of arguments
     */
    @Override
    public int run(@NotNull ModContext context) {
        return context.getArguments().getTexts().size();
    }
}

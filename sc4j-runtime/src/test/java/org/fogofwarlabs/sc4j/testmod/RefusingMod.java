package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * A test mod that refuses every run in {@link #load}, as a mod does for an unsupported installation.
 */
public final class RefusingMod implements Mod {
    /**
     * Creates a {@link RefusingMod} instance.
     */
    public RefusingMod() {
        // The test mod has no state.
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run ({@link ModRun#getContext()}).
     * <p>
     * A mod that refuses the run throws before it registers anything and releases what it opened itself.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     * @throws ModException if the mod refuses the run, which this test mod always does for its unsupported installation
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
        throw ModException.create("The installation {0} is not supported.", context.getSettings().get(SettingKey.of("dataDirectory", Path.class)));
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        // The test mod opened nothing.
    }
}

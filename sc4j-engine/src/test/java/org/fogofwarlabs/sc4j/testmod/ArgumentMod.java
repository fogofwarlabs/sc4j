package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.jetbrains.annotations.NotNull;

/**
 * A mod entry for the loader tests whose only constructor takes an argument.
 */
public final class ArgumentMod implements Mod {
    private final @NotNull String name;

    /**
     * Creates a {@link ArgumentMod} instance.
     *
     * @param name a name the loader cannot supply
     */
    public ArgumentMod(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name given to the constructor
     */
    public @NotNull String getName() {
        return this.name;
    }


    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run
     * ({@link ModRun#getContext()}).
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        // The test mod needs and registers nothing.
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        // The test mod opened nothing.
    }
}

package org.fogofwarlabs.sc4j.engine.mod;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a game loaded into the engine; exactly one runs per mod host ({@link org.fogofwarlabs.sc4j.engine.mod.host.ModHost}). The
 * manifest's {@code entry} names the implementing class, which needs a public constructor without arguments.
 * <p>
 * The host calls {@link #load} once and {@link #close} when the run ends, if {@link #load} returned.
 */
public interface Mod {
    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run ({@link ModRun#getContext()}).
     * <p>
     * A mod that refuses the run throws before it registers anything and releases what it opened itself.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     * @throws ModException if the mod refuses the run, for example for unsupported external data
     */
    void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException;

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    void close();
}

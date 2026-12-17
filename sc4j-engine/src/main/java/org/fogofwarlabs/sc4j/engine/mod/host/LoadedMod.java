package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds a mod created from its source, the class loader of its classes, the identity data of the mods it requires and what releases its
 * class loaders. Closing it runs the releases in reverse order; the mod's own {@link Mod#close()} is the mod host's part of the shutdown sequence.
 */
final class LoadedMod implements AutoCloseable {
    private final @NotNull Mod mod;
    private final @NotNull ClassLoader classLoader;
    private final @NotNull List<byte @NotNull []> requirementData;

    private final @NotNull List<IgnoreException.@NotNull Callback> releases;

    /**
     * Creates a {@link LoadedMod} instance.
     *
     * @param mod             the created mod
     * @param classLoader     the class loader of the mod's classes
     * @param requirementData the identity data of the required mods, in resolution order, copied
     * @param releases        what releases the class loaders, in acquisition order, copied
     */
    LoadedMod(@NotNull Mod mod, @NotNull ClassLoader classLoader, @NotNull List<byte @NotNull []> requirementData,
              @NotNull List<IgnoreException.@NotNull Callback> releases) {
        this.mod             = mod;
        this.classLoader     = classLoader;
        this.requirementData = List.copyOf(requirementData);

        this.releases = List.copyOf(releases);
    }

    /**
     * @return the created mod
     */
    @NotNull Mod getMod() {
        return this.mod;
    }

    /**
     * @return the class loader of the mod's classes
     */
    @NotNull ClassLoader getClassLoader() {
        return this.classLoader;
    }

    /**
     * @return the identity data of the required mods, in resolution order
     */
    @NotNull List<byte @NotNull []> getRequirementData() {
        return this.requirementData;
    }

    /**
     * Runs the releases in reverse order; classes already loaded stay usable.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.releases.reversed().toArray(IgnoreException.Callback[]::new)
        );
    }
}

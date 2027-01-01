package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds the class loader of a mod's classes, the identity data of the mods it requires and what releases the class loaders. Closing it runs the
 * releases in reverse order.
 */
final class LoadedMod implements AutoCloseable {
    private final @NotNull ClassLoader classLoader;
    private final @NotNull List<byte @NotNull []> requirementData;

    private final @NotNull List<IgnoreException.@NotNull Callback> releases;

    /**
     * Creates a {@link LoadedMod} instance.
     *
     * @param classLoader     the class loader of the mod's classes
     * @param requirementData the identity data of the required mods, in resolution order, copied
     * @param releases        what releases the class loaders, in acquisition order, copied
     */
    LoadedMod(@NotNull ClassLoader classLoader, @NotNull List<byte @NotNull []> requirementData,
              @NotNull List<IgnoreException.@NotNull Callback> releases) {
        this.classLoader     = classLoader;
        this.requirementData = List.copyOf(requirementData);

        this.releases = List.copyOf(releases);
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

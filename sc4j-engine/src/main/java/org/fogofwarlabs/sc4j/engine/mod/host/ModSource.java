package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.jetbrains.annotations.NotNull;

/**
 * Provides the mod a {@link ModHost} runs: its validated manifest, the created entry with the class loader of its classes, and the digest of
 * its content for the run's mod identity. A mod jar is a {@link JarModSource}; a mod instance of the caller's own class path (a test, a tool, an
 * embedding program) is an {@link InstanceModSource}.
 */
public abstract sealed class ModSource permits JarModSource, InstanceModSource {
    /**
     * Creates a {@link ModSource} instance.
     */
    ModSource() {
    }

    /**
     * @return the validated manifest of the mod
     */
    public abstract @NotNull ModManifest getManifest();

    /**
     * Creates the mod with the class loaders it needs; the mod host closes the result when the run ends.
     *
     * @param options the options of the mod host: the install with the mods a jar requires, and the parent class loader
     * @return the created mod with its class loader
     * @throws ModException if a required mod is missing or unusable, or the entry cannot be created
     */
    abstract @NotNull LoadedMod load(@NotNull ModHostOptions options) throws ModException;

    /**
     * Computes the digest of the mod's content for the run's mod identity.
     *
     * @return the SHA-256 digest
     * @throws ModException if the content cannot be read
     */
    abstract byte @NotNull [] computeContentDigest() throws ModException;
}

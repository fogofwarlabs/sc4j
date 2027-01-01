package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.jetbrains.annotations.NotNull;

/**
 * Provides the mod a {@link ModHost} runs: its validated manifest, the class loader of its classes, the mod and its tools created from them, and the
 * digest of its content for the run's mod identity. A mod jar is a {@link JarModSource}; a mod instance of the caller's own class path (a test, a
 * tool, an embedding program) is an {@link InstanceModSource}.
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
     * Opens the class loaders of the mod's classes; the mod host closes the result when the run ends. No class of the mod is initialized.
     *
     * @param options the options of the mod host: the install with the mods a jar requires, and the parent class loader
     * @return the opened classes of the mod
     * @throws ModException if a required mod is missing or unusable, or a mod uses what is not open to mods
     */
    abstract @NotNull LoadedMod load(@NotNull ModHostOptions options) throws ModException;

    /**
     * Creates the mod: the manifest's {@code entry}.
     *
     * @param classLoader the class loader of the mod's classes
     * @return the mod, not loaded yet
     * @throws ModException if the mod cannot be created
     */
    abstract @NotNull Mod createMod(@NotNull ClassLoader classLoader) throws ModException;

    /**
     * Creates a tool of the mod: the class the tool's entry names.
     *
     * @param classLoader the class loader of the mod's classes
     * @param tool        the entry of the manifest's {@code tools}
     * @return the created tool
     * @throws ModException if the tool cannot be created
     */
    abstract @NotNull ModTool createTool(@NotNull ClassLoader classLoader, @NotNull ModToolEntry tool) throws ModException;

    /**
     * Computes the digest of the mod's content for the run's mod identity.
     *
     * @return the SHA-256 digest
     * @throws ModException if the content cannot be read
     */
    abstract byte @NotNull [] computeContentDigest() throws ModException;
}

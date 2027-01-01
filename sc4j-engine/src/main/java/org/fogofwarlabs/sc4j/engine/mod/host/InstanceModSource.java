package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Provides a mod instance of the caller's own class path, for tests, tools and programs that embed a mod: no jar is read and no class loader
 * is created. The mods the manifest requires are on the same class path, so the mod host resolves no requirement for it; its content digest
 * is all zero bytes, so its identity differs from the identity of any jar of the mod.
 */
public final class InstanceModSource extends ModSource {
    /**
     * Creates an {@link InstanceModSource} instance.
     *
     * @param manifest the validated manifest of the mod
     * @param mod      the mod, not loaded yet; a mod host loads it once
     * @return the created {@link InstanceModSource} instance
     */
    public static @NotNull InstanceModSource of(@NotNull ModManifest manifest, @NotNull Mod mod) {
        return new InstanceModSource(manifest, mod);
    }


    private final @NotNull ModManifest manifest;
    private final @NotNull Mod mod;

    /**
     * Creates an {@link InstanceModSource} instance.
     *
     * @param manifest the validated manifest of the mod
     * @param mod      the mod
     */
    private InstanceModSource(@NotNull ModManifest manifest, @NotNull Mod mod) {
        this.manifest = manifest;
        this.mod      = mod;
    }

    /**
     * @return the validated manifest of the mod
     */
    @Override
    public @NotNull ModManifest getManifest() {
        return this.manifest;
    }


    /**
     * Opens the class loaders of the mod's classes; the mod host closes the result when the run ends.
     * <p>
     * Takes the class loader of the instance's class; nothing is released.
     *
     * @param options the options of the mod host
     * @return the class loader of the instance's class
     */
    @Override
    @NotNull LoadedMod load(@NotNull ModHostOptions options) {
        return new LoadedMod(this.mod.getClass().getClassLoader(), List.of(), List.of());
    }

    /**
     * Creates the mod: the manifest's {@code entry}.
     *
     * @param classLoader the class loader of the mod's classes
     * @return the instance of the caller
     */
    @Override
    @NotNull Mod createMod(@NotNull ClassLoader classLoader) {
        return this.mod;
    }

    /**
     * Creates a tool of the mod: the class the tool's entry names.
     *
     * @param classLoader the class loader of the mod's classes
     * @param tool        the entry of the manifest's {@code tools}
     * @return the created tool
     * @throws ModException if the tool cannot be created
     */
    @Override
    @NotNull ModTool createTool(@NotNull ClassLoader classLoader, @NotNull ModToolEntry tool) throws ModException {
        return ModLoader.createEntry(ModTool.class, tool.getEntry(), classLoader, this.manifest.getId());
    }

    /**
     * Computes the digest of the mod's content for the run's mod identity.
     *
     * @return {@value DigestUtils#SHA_256_LENGTH} zero bytes
     */
    @Override
    byte @NotNull [] computeContentDigest() {
        return new byte[DigestUtils.SHA_256_LENGTH];
    }
}

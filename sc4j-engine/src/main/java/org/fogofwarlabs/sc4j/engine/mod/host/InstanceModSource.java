package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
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
     * Creates the mod with the class loaders it needs; the mod host closes the result when the run ends.
     * <p>
     * Hands over the instance with the class loader of its class; nothing is released.
     *
     * @param options the options of the mod host
     * @return the instance with its class loader
     */
    @Override
    @NotNull LoadedMod load(@NotNull ModHostOptions options) {
        return new LoadedMod(this.mod, this.mod.getClass().getClassLoader(), List.of(), List.of());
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

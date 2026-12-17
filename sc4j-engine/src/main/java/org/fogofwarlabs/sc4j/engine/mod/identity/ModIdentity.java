package org.fogofwarlabs.sc4j.engine.mod.identity;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.List;

/**
 * Identifies what a run runs, the mod form of the {@link SessionIdentity}: the engine API version of the runtime, the mod id and version of
 * its manifest, the content digest of the mod jar ({@link ModContentDigestUtils}) and the digest of the identity data the mod added
 * ({@link ModRegistration#addIdentityData}). Two runs are compatible only when their identities are equal.
 * <p>
 * The engine is responsible for the jar only; a mod that uses external data decides itself whether to add that data's version or digest.
 */
public final class ModIdentity implements SessionIdentity {
    /**
     * Creates a {@link ModIdentity} instance for a run.
     *
     * @param engine        the engine API version of the runtime
     * @param manifest      the manifest of the mod
     * @param contentDigest the content digest of the mod jar
     * @param identityData  the identity data the mod added, in the order it added them
     * @return the created {@link ModIdentity} instance
     */
    public static @NotNull ModIdentity create(@NotNull EngineVersion engine, @NotNull ModManifest manifest, byte @NotNull [] contentDigest,
                                              @NotNull List<byte @NotNull []> identityData) {
        MessageDigest dataDigest = DigestUtils.newSha256();
        ByteBuffer size = ByteBuffer.allocate(Integer.BYTES);

        for (byte[] data : identityData) {
            dataDigest.update(size.clear().putInt(data.length).array());
            dataDigest.update(data);
        }

        return new ModIdentity(engine, manifest.getId(), manifest.getVersion(), contentDigest.clone(), dataDigest.digest());
    }


    private final @NotNull EngineVersion engine;
    private final @NotNull String modId;
    private final @NotNull SemanticVersion modVersion;

    private final byte @NotNull [] contentDigest;
    private final byte @NotNull [] dataDigest;

    /**
     * Creates a {@link ModIdentity} instance.
     *
     * @param engine        the engine API version
     * @param modId         the mod id
     * @param modVersion    the mod version
     * @param contentDigest the content digest of the mod jar
     * @param dataDigest    the digest of the identity data
     */
    private ModIdentity(@NotNull EngineVersion engine, @NotNull String modId, @NotNull SemanticVersion modVersion,
                        byte @NotNull [] contentDigest, byte @NotNull [] dataDigest) {
        this.engine     = engine;
        this.modId      = modId;
        this.modVersion = modVersion;

        this.contentDigest = contentDigest;
        this.dataDigest    = dataDigest;
    }

    /**
     * @return the engine API version of the runtime, such as {@code 0.1}
     */
    @Override
    public @NotNull String getEngineVersion() {
        return this.engine.toString();
    }

    /**
     * @return the mod id
     */
    @Override
    public @NotNull String getModId() {
        return this.modId;
    }

    /**
     * @return the mod version
     */
    @Override
    public @NotNull SemanticVersion getModVersion() {
        return this.modVersion;
    }

    /**
     * @return a copy of the content digest of the mod jar
     */
    @Override
    public byte @NotNull [] getContentDigest() {
        return this.contentDigest.clone();
    }

    /**
     * @return a copy of the digest of the identity data the mod added
     */
    @Override
    public byte @NotNull [] getDataDigest() {
        return this.dataDigest.clone();
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Equal to any {@link SessionIdentity} without a differing part ({@link #findMismatch}).
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SessionIdentity identity && this.findMismatch(identity) == null;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Returns {@link SessionIdentity#hashCode(SessionIdentity)}.
     */
    @Override
    public int hashCode() {
        return SessionIdentity.hashCode(this);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns {@link #describe()}.
     */
    @Override
    public @NotNull String toString() {
        return this.describe();
    }
}

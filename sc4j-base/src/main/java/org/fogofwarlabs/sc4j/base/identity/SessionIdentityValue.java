package org.fogofwarlabs.sc4j.base.identity;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the parts of a {@link SessionIdentity} that was created from its parts or read from its wire form.
 */
final class SessionIdentityValue implements SessionIdentity {
    private final @NotNull String engineVersion;

    private final @NotNull String modId;
    private final @NotNull SemanticVersion modVersion;

    private final byte @NotNull [] contentDigest;
    private final byte @NotNull [] dataDigest;

    /**
     * Creates a {@link SessionIdentityValue} instance.
     *
     * @param engineVersion the engine API version
     * @param modId         the mod id
     * @param modVersion    the mod version
     * @param contentDigest the digest of the mod's contents, owned by the instance
     * @param dataDigest    the digest of the identity data, owned by the instance
     */
    SessionIdentityValue(@NotNull String engineVersion, @NotNull String modId, @NotNull SemanticVersion modVersion,
                         byte @NotNull [] contentDigest, byte @NotNull [] dataDigest) {
        this.engineVersion = engineVersion;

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
        return this.engineVersion;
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
     * @return a copy of the digest of the mod's contents, {@value #SHORT_DIGEST_LENGTH} to {@value #MAXIMUM_DIGEST_LENGTH} bytes
     */
    @Override
    public byte @NotNull [] getContentDigest() {
        return this.contentDigest.clone();
    }

    /**
     * @return a copy of the digest of the identity data the mod added, {@value #SHORT_DIGEST_LENGTH} to {@value #MAXIMUM_DIGEST_LENGTH} bytes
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

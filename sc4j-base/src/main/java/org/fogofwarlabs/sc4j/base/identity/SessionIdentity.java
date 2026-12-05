package org.fogofwarlabs.sc4j.base.identity;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Identifies exactly what runs in a game session: the engine API version, the mod id and version, the digest of the mod's contents and the
 * digest of the identity data the mod added. Lockstep games, network lobbies, room discovery, Beacon.Link rooms, replays and saved games take
 * it; two sessions play together and a file loads only when the identities are equal.
 * <p>
 * The wire form ({@link #write}, {@link #read}): the engine API version, the mod id and the mod version as modified UTF-8 strings
 * ({@link DataOutput#writeUTF}), then the content digest and the identity data digest, each as its length (one byte) and its bytes.
 * <p>
 * Two identities are equal when every part is equal, whatever their classes: an implementation's {@code equals} returns
 * {@code findMismatch(other) == null} for any other {@link SessionIdentity} and its {@code hashCode} is {@link #hashCode(SessionIdentity)}.
 */
public interface SessionIdentity {
    /**
     * The length of the digest prefix that {@link #describe()} shows, and the shortest digest of the wire form.
     */
    int SHORT_DIGEST_LENGTH = 8;
    /**
     * The longest digest of the wire form, whose length is one byte.
     */
    int MAXIMUM_DIGEST_LENGTH = 0xFF;

    /**
     * Creates a {@link SessionIdentity} instance from its parts.
     *
     * @param engineVersion the engine API version, such as {@code 0.1}
     * @param modId         the mod id
     * @param modVersion    the mod version
     * @param contentDigest the digest of the mod's contents
     * @param dataDigest    the digest of the identity data the mod added
     * @return the created {@link SessionIdentity} instance
     * @throws IllegalArgumentException if the engine version or the mod id is empty, or a digest has no wire form
     */
    static @NotNull SessionIdentity of(@NotNull String engineVersion, @NotNull String modId, @NotNull SemanticVersion modVersion,
                                       byte @NotNull [] contentDigest, byte @NotNull [] dataDigest) {
        if (engineVersion.isEmpty() || modId.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A session identity needs an engine version and a mod id: \"{0}\", \"{1}\"",
                                                         engineVersion, modId);
        }

        checkDigest(contentDigest);
        checkDigest(dataDigest);

        return new SessionIdentityValue(engineVersion, modId, modVersion, contentDigest.clone(), dataDigest.clone());
    }

    /**
     * Reads an identity in its wire form.
     *
     * @param input the input
     * @return the read identity
     * @throws IOException if the input ends early or holds no identity of the wire form
     */
    static @NotNull SessionIdentity read(@NotNull DataInput input) throws IOException {
        String engineVersion = input.readUTF();
        String modId = input.readUTF();
        String modVersion = input.readUTF();
        byte[] contentDigest = readDigest(input);
        byte[] dataDigest = readDigest(input);

        try {
            return of(engineVersion, modId, SemanticVersion.parse(modVersion), contentDigest, dataDigest);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid session identity: {0} {1} (engine {2})", modId, modVersion, engineVersion);
        }
    }

    /**
     * Computes the hash code that every implementation returns: the hash codes of the mod id and the content digest combined.
     *
     * @param identity the identity
     * @return the hash code of the identity
     */
    static int hashCode(@NotNull SessionIdentity identity) {
        return identity.getModId().hashCode() ^ Arrays.hashCode(identity.getContentDigest());
    }

    private static void checkDigest(byte @NotNull [] digest) {
        if (digest.length < SHORT_DIGEST_LENGTH || digest.length > MAXIMUM_DIGEST_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A session identity digest of {0} bytes has no wire form.", digest.length);
        }
    }

    private static void writeDigest(@NotNull DataOutput output, byte @NotNull [] digest) throws IOException {
        if (digest.length < SHORT_DIGEST_LENGTH || digest.length > MAXIMUM_DIGEST_LENGTH) {
            throw Exceptions.newIOException("A session identity digest of {0} bytes has no wire form.", digest.length);
        }

        output.writeByte(digest.length);
        output.write(digest);
    }

    private static byte @NotNull [] readDigest(@NotNull DataInput input) throws IOException {
        int length = input.readUnsignedByte();

        if (length < SHORT_DIGEST_LENGTH) {
            throw Exceptions.newIOException("Invalid session identity digest length: {0}", length);
        }

        byte[] digest = new byte[length];

        input.readFully(digest);

        return digest;
    }


    /**
     * @return the engine API version of the runtime, such as {@code 0.1}
     */
    @NotNull String getEngineVersion();

    /**
     * @return the mod id
     */
    @NotNull String getModId();

    /**
     * @return the mod version
     */
    @NotNull SemanticVersion getModVersion();

    /**
     * @return a copy of the digest of the mod's contents, {@value #SHORT_DIGEST_LENGTH} to {@value #MAXIMUM_DIGEST_LENGTH} bytes
     */
    byte @NotNull [] getContentDigest();

    /**
     * @return a copy of the digest of the identity data the mod added, {@value #SHORT_DIGEST_LENGTH} to {@value #MAXIMUM_DIGEST_LENGTH} bytes
     */
    byte @NotNull [] getDataDigest();


    /**
     * Finds the first part in which another identity differs from this one: the engine version, the mod id, the mod version, the content
     * digest, the identity data digest.
     *
     * @param other the other identity
     * @return the first differing part, or {@code null} if the identities are equal
     */
    default @Nullable SessionIdentityMismatch findMismatch(@NotNull SessionIdentity other) {
        if (!this.getEngineVersion().equals(other.getEngineVersion())) {
            return SessionIdentityMismatch.ENGINE_VERSION;
        }

        if (!this.getModId().equals(other.getModId())) {
            return SessionIdentityMismatch.MOD_ID;
        }

        if (!this.getModVersion().equals(other.getModVersion())) {
            return SessionIdentityMismatch.MOD_VERSION;
        }

        if (!Arrays.equals(this.getContentDigest(), other.getContentDigest())) {
            return SessionIdentityMismatch.MOD_CONTENT;
        }

        if (!Arrays.equals(this.getDataDigest(), other.getDataDigest())) {
            return SessionIdentityMismatch.IDENTITY_DATA;
        }

        return null;
    }

    /**
     * Writes the identity in its wire form.
     *
     * @param output the output
     * @throws IOException if the output cannot be written or a digest has no wire form
     */
    default void write(@NotNull DataOutput output) throws IOException {
        output.writeUTF(this.getEngineVersion());
        output.writeUTF(this.getModId());
        output.writeUTF(this.getModVersion().toString());
        writeDigest(output, this.getContentDigest());
        writeDigest(output, this.getDataDigest());
    }

    /**
     * Describes the identity on one line for logs and messages.
     *
     * @return the line, such as {@code my-mod 1.0.0 (engine 0.1, content 1a2b3c4d5e6f7a8b, data 0f1e2d3c4b5a6978)}
     */
    default @NotNull String describe() {
        HexFormat hex = HexFormat.of();

        return this.getModId() + " " + this.getModVersion() + " (engine " + this.getEngineVersion() +
               ", content " + hex.formatHex(this.getContentDigest(), 0, SHORT_DIGEST_LENGTH) +
               ", data " + hex.formatHex(this.getDataDigest(), 0, SHORT_DIGEST_LENGTH) + ")";
    }
}

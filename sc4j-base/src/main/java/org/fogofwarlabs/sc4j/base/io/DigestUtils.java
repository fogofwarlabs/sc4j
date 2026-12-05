package org.fogofwarlabs.sc4j.base.io;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Creates SHA-256 digests, the one content digest of SC4J. Every Java runtime provides SHA-256, so its absence is an
 * {@link AssertionError}.
 */
public final class DigestUtils {
    /**
     * The JDK name of the SHA-256 algorithm.
     */
    public static final @NotNull String SHA_256 = "SHA-256";
    /**
     * The length in bytes of a SHA-256 digest.
     */
    public static final int SHA_256_LENGTH = 32;

    /**
     * Creates a SHA-256 digest for incremental updates.
     *
     * @return the created {@link MessageDigest} instance
     * @throws AssertionError if the Java runtime has no SHA-256 algorithm
     */
    public static @NotNull MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance(SHA_256);
        } catch (NoSuchAlgorithmException exception) {
            throw Exceptions.newAssertionError(exception, "Required {0} algorithm is unavailable", SHA_256);
        }
    }

    /**
     * Computes the SHA-256 digest of bytes.
     *
     * @param contents the bytes
     * @return the {@value #SHA_256_LENGTH} digest bytes
     * @throws AssertionError if the Java runtime has no SHA-256 algorithm
     */
    public static byte @NotNull [] sha256(byte @NotNull [] contents) {
        return newSha256().digest(contents);
    }

    /**
     * Computes the SHA-256 digest of bytes as text.
     *
     * @param contents the bytes
     * @return the lowercase hexadecimal digest
     * @throws AssertionError if the Java runtime has no SHA-256 algorithm
     */
    public static @NotNull String sha256Hex(byte @NotNull [] contents) {
        return HexFormat.of().formatHex(sha256(contents));
    }


    private DigestUtils() {
    }
}

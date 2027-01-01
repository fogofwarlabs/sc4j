package org.fogofwarlabs.sc4j.base.io;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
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
     * The size of the blocks a file is read in for its digest.
     */
    private static final int READ_BLOCK_SIZE = 0x10000;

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
     * Computes the SHA-256 digest of a file's contents, read in blocks, so the file is never held in memory as a whole.
     *
     * @param file the file
     * @return the {@value #SHA_256_LENGTH} digest bytes
     * @throws IOException    if the file cannot be read
     * @throws AssertionError if the Java runtime has no SHA-256 algorithm
     */
    public static byte @NotNull [] sha256(@NotNull Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            return sha256(input);
        }
    }

    /**
     * Computes the SHA-256 digest of the rest of a stream, read in blocks.
     *
     * @param input the stream, which the caller closes
     * @return the {@value #SHA_256_LENGTH} digest bytes
     * @throws IOException    if the stream cannot be read
     * @throws AssertionError if the Java runtime has no SHA-256 algorithm
     */
    public static byte @NotNull [] sha256(@NotNull InputStream input) throws IOException {
        MessageDigest digest = newSha256();
        byte[] block = new byte[READ_BLOCK_SIZE];

        for (int read = input.read(block); read >= 0; read = input.read(block)) {
            digest.update(block, 0, read);
        }

        return digest.digest();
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

package org.fogofwarlabs.sc4j.base.io;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.SplittableRandom;

/**
 * Tests the SHA-256 digests: the known digest of a text, the digest length, incremental updates and the digest of a file or the rest of a stream read
 * in blocks.
 */
final class DigestUtilsTest {
    private static final byte @NotNull [] TEXT = "abc".getBytes(StandardCharsets.US_ASCII);
    private static final @NotNull String TEXT_DIGEST = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private static final int FILE_LENGTH = 200_000;
    private static final long FILE_SEED = 1L;

    @Test
    void sha256_hex_should_give_the_known_digest_of_a_text() {
        Assertions.assertEquals(TEXT_DIGEST, DigestUtils.sha256Hex(TEXT));
        Assertions.assertEquals(DigestUtils.SHA_256_LENGTH, DigestUtils.sha256(TEXT).length);
    }

    @Test
    void new_sha256_should_digest_updates_like_the_whole_contents() {
        MessageDigest digest = DigestUtils.newSha256();

        digest.update(TEXT, 0, 1);
        digest.update(TEXT, 1, TEXT.length - 1);

        Assertions.assertArrayEquals(DigestUtils.sha256(TEXT), digest.digest());
    }

    @Test
    void sha256_should_digest_a_file_like_its_contents(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = new byte[FILE_LENGTH];

        new SplittableRandom(FILE_SEED).nextBytes(contents);

        Path file = Files.write(folder.resolve("file"), contents);

        Assertions.assertArrayEquals(DigestUtils.sha256(contents), DigestUtils.sha256(file));
        Assertions.assertArrayEquals(DigestUtils.sha256(new byte[0]), DigestUtils.sha256(Files.write(folder.resolve("empty"), new byte[0])));
    }

    @Test
    void sha256_should_digest_the_rest_of_a_stream() throws IOException {
        ByteArrayInputStream input = new ByteArrayInputStream("xabc".getBytes(StandardCharsets.US_ASCII));

        input.skipNBytes(1L);

        Assertions.assertArrayEquals(DigestUtils.sha256(TEXT), DigestUtils.sha256(input));
    }
}

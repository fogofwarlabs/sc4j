package org.fogofwarlabs.sc4j.base.io;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Tests the SHA-256 digests: the known digest of a text, the digest length and incremental updates.
 */
final class DigestUtilsTest {
    private static final byte @NotNull [] TEXT = "abc".getBytes(StandardCharsets.US_ASCII);
    private static final @NotNull String TEXT_DIGEST = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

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
}

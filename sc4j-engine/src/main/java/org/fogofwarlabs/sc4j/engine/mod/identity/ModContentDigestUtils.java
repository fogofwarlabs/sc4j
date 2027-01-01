package org.fogofwarlabs.sc4j.engine.mod.identity;

import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Computes the content digest of a mod jar: SHA-256 over every file entry in entry-name order, each as its UTF-8 name, a
 * zero byte, its size as eight big-endian bytes and its contents. Directory entries, timestamps, compression and the
 * order of entries in the jar do not change the digest; any change of a name or of a file's bytes does.
 */
public final class ModContentDigestUtils {
    /**
     * Computes the content digest of an opened jar, over the same class bytes that are checked and loaded.
     *
     * @param jar the opened mod jar
     * @return the SHA-256 digest
     * @throws IOException if an entry cannot be read
     */
    public static byte @NotNull [] compute(@NotNull ModJar jar) throws IOException {
        MessageDigest digest = DigestUtils.newSha256();
        ByteBuffer size = ByteBuffer.allocate(Long.BYTES);

        for (String entryName : jar.getEntryNames()) {
            byte[] contents;

            try (InputStream input = jar.openEntry(entryName)) {
                contents = input.readAllBytes();
            }

            digest.update(entryName.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(size.clear().putLong(contents.length).array());
            digest.update(contents);
        }

        return digest.digest();
    }


    private ModContentDigestUtils() {
    }
}

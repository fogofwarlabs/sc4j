package org.fogofwarlabs.sc4j.base.identity;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Arrays;

/**
 * Tests that a session identity names the first differing part, survives its wire form, also inside a serialized refusal
 * ({@link SessionIdentityException}), and equals every identity of the same parts.
 */
final class SessionIdentityTest {
    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "example";
    private static final @NotNull SemanticVersion MOD_VERSION = SemanticVersion.parse("1.0.0");
    private static final int DIGEST_LENGTH = 32;

    private static byte @NotNull [] createDigest(int value) {
        byte[] digest = new byte[DIGEST_LENGTH];

        Arrays.fill(digest, (byte) value);

        return digest;
    }

    private static @NotNull SessionIdentity createIdentity(int content, int data) {
        return SessionIdentity.of(ENGINE_VERSION, MOD_ID, MOD_VERSION, createDigest(content), createDigest(data));
    }

    private static byte @NotNull [] write(@NotNull SessionIdentity identity) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        identity.write(new DataOutputStream(bytes));

        return bytes.toByteArray();
    }

    @Test
    void find_mismatch_should_name_the_first_differing_part() {
        SessionIdentity identity = createIdentity(1, 2);
        SessionIdentity otherEngine = SessionIdentity.of("2.0", MOD_ID, MOD_VERSION, createDigest(1), createDigest(2));
        SessionIdentity otherMod = SessionIdentity.of(ENGINE_VERSION, "other", MOD_VERSION, createDigest(1), createDigest(2));
        SessionIdentity otherVersion = SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse("1.0.1"), createDigest(1), createDigest(2));

        Assertions.assertNull(identity.findMismatch(createIdentity(1, 2)));
        Assertions.assertEquals(SessionIdentityMismatch.ENGINE_VERSION, identity.findMismatch(otherEngine));
        Assertions.assertEquals(SessionIdentityMismatch.MOD_ID, identity.findMismatch(otherMod));
        Assertions.assertEquals(SessionIdentityMismatch.MOD_VERSION, identity.findMismatch(otherVersion));
        Assertions.assertEquals(SessionIdentityMismatch.MOD_CONTENT, identity.findMismatch(createIdentity(3, 2)));
        Assertions.assertEquals(SessionIdentityMismatch.IDENTITY_DATA, identity.findMismatch(createIdentity(1, 3)));
    }

    @Test
    void identities_of_the_same_parts_should_be_equal() {
        SessionIdentity identity = createIdentity(1, 2);

        Assertions.assertEquals(identity, createIdentity(1, 2));
        Assertions.assertEquals(identity.hashCode(), createIdentity(1, 2).hashCode());
        Assertions.assertNotEquals(identity, createIdentity(1, 3));
        Assertions.assertEquals("example 1.0.0 (engine 0.1, content 0101010101010101, data 0202020202020202)", identity.describe());
    }

    @Test
    void read_should_return_the_identity_that_write_wrote() throws IOException {
        SessionIdentity identity = createIdentity(1, 2);
        SessionIdentity read = SessionIdentity.read(new DataInputStream(new ByteArrayInputStream(write(identity))));

        Assertions.assertEquals(identity, read);
        Assertions.assertNull(identity.findMismatch(read));
        Assertions.assertThrows(IOException.class, () -> SessionIdentity.read(new DataInputStream(new ByteArrayInputStream(new byte[]{0, 1, 'x'}))));
    }

    @Test
    void of_should_reject_a_digest_without_wire_form() {
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> SessionIdentity.of(ENGINE_VERSION, MOD_ID, MOD_VERSION, new byte[1], createDigest(2)));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> SessionIdentity.of(ENGINE_VERSION, "", MOD_VERSION, createDigest(1), createDigest(2)));
    }

    @Test
    void refusal_keeps_the_recorded_identity_through_serialization() throws Exception {
        SessionIdentity recorded = createIdentity(1, 2);
        SessionIdentity local = createIdentity(3, 2);
        SessionIdentityException refusal = SessionIdentityException.create("replay", SessionIdentityMismatch.MOD_CONTENT, recorded, local);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(refusal);
        }

        SessionIdentityException read;

        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            read = (SessionIdentityException) input.readObject();
        }

        Assertions.assertEquals(refusal.getMessage(), read.getMessage());
        Assertions.assertEquals(SessionIdentityMismatch.MOD_CONTENT, read.getMismatch());
        Assertions.assertEquals(recorded, read.getRecordedIdentity());
    }
}

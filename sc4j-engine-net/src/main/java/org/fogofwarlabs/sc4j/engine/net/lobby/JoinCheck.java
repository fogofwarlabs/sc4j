package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Checks a joiner's greeting at the host of a room, the same on every network: the lobby protocol version, the joiner's
 * {@link SessionIdentity} against the host's (the engine API version included), whether the room still takes joiners, the password of a private
 * room and whether the room has a free place. A refused joiner gets the reason as a value ({@link JoinRefusal}) with the host's identity.
 * The joiner proves the password with its digest ({@link #digestPassword}); the password itself is never sent. On a network that checked the
 * password before the greeting arrived ({@link PublishedRoom#isCheckingPassword()}) the check skips it.
 */
public final class JoinCheck {
    /**
     * The lobby protocol version a joiner greets with.
     */
    public static final int PROTOCOL_VERSION = 1;

    private static final byte @NotNull [] NO_PASSWORD = new byte[0];

    /**
     * Creates the digest of a password, which a joiner greets with: empty for no password, its UTF-8 bytes' SHA-256 otherwise.
     *
     * @param password the password, empty for none
     * @return the digest
     */
    public static byte @NotNull [] digestPassword(@NotNull String password) {
        return password.isEmpty() ? NO_PASSWORD : DigestUtils.sha256(password.getBytes(StandardCharsets.UTF_8));
    }


    private final @NotNull SessionIdentity identity;
    private final byte @NotNull [] passwordDigest;

    /**
     * Creates a {@link JoinCheck} instance.
     *
     * @param identity the host's session identity, which every joiner must share
     * @param password the room's password, empty for a public room
     */
    public JoinCheck(@NotNull SessionIdentity identity, @NotNull String password) {
        this.identity       = identity;
        this.passwordDigest = digestPassword(password);
    }

    /**
     * @return the host's session identity
     */
    public @NotNull SessionIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return {@code true} if the room has a password, {@code false} otherwise
     */
    public boolean hasPassword() {
        return this.passwordDigest.length > 0;
    }


    /**
     * Checks a joiner's greeting.
     *
     * @param protocolVersion the lobby protocol version the joiner greets with
     * @param joiner          the joiner's session identity, or {@code null} if its greeting had none that could be read
     * @param passwordDigest  the digest of the password the joiner gives ({@link #digestPassword})
     * @param passwordChecked {@code true} if the network checked the joiner's password already, {@code false} to compare the digest
     * @param room            the room
     * @param open            {@code true} if the room takes joiners, {@code false} once its game started
     * @return the refusal, or {@code null} if the joiner may join
     */
    public @Nullable JoinRefusal check(int protocolVersion, @Nullable SessionIdentity joiner,
                                       byte @NotNull [] passwordDigest, boolean passwordChecked,
                                       @NotNull RoomState room, boolean open) {
        if (protocolVersion != PROTOCOL_VERSION || joiner == null) {
            return JoinRefusal.PROTOCOL_VERSION;
        }

        SessionIdentityMismatch mismatch = this.identity.findMismatch(joiner);

        if (mismatch != null) {
            return JoinRefusal.of(mismatch);
        }

        if (!open) {
            return JoinRefusal.GAME_STARTED;
        }

        if (!passwordChecked && !MessageDigest.isEqual(this.passwordDigest, passwordDigest)) {
            return JoinRefusal.WRONG_PASSWORD;
        }

        return room.isFull() ? JoinRefusal.ROOM_FULL : null;
    }
}

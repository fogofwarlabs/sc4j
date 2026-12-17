package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.crypto.Mac;
import javax.crypto.ShortBufferException;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

/**
 * Wraps a datagram link so that only the holders of a room key exchange datagrams over it: every sent datagram gets a tag, the first
 * {@value #TAG_LENGTH} bytes of the HMAC-SHA256 of its bytes under the key, after its last byte; a received datagram whose tag does not match
 * is dropped. The key is {@value #KEY_LENGTH} random bytes that the room host draws when it starts the game and sends with the start
 * ({@link #createKey()}). The link of one port of a network tags under the port's own key, the HMAC-SHA256 of the port number (one byte)
 * under the room key ({@link #AuthenticatedDatagramLink(DatagramLink, byte[], int)}), so a datagram tagged for one port is dropped on every
 * other.
 * <p>
 * The tag proves that a datagram comes from a machine that took part in the room's lobby; it does not hide the datagram and does not tell a
 * repeated datagram from the original, which the protocols above ignore as a duplicate. It protects the game and message ports of a network
 * that does not authenticate its datagrams itself ({@link GameNetwork#isAuthenticated()}) against the datagrams of other rooms and of
 * machines outside the room.
 * <p>
 * The wrapper is not thread-safe, like the protocols that use it.
 *
 * @param <A> the type of the addresses
 */
public final class AuthenticatedDatagramLink<A> implements DatagramLink<A> {
    /**
     * The length of a room key in bytes.
     */
    public static final int KEY_LENGTH = 32;
    /**
     * The length of the tag after every datagram in bytes.
     */
    public static final int TAG_LENGTH = 16;

    private static final @NotNull String MAC_ALGORITHM = "HmacSHA256";
    private static final int MAC_LENGTH = 32;

    /**
     * Draws a room key from a secure random generator.
     *
     * @return the key, {@value #KEY_LENGTH} bytes
     */
    public static byte @NotNull [] createKey() {
        byte[] key = new byte[KEY_LENGTH];

        new SecureRandom().nextBytes(key);

        return key;
    }

    private static byte @NotNull [] createPortKey(byte @NotNull [] key, int port) {
        if (key.length != KEY_LENGTH) {
            throw Exceptions.newIllegalArgumentException("Invalid room key length: {0}", key.length);
        }

        if (port < 0 || port > DatagramPorts.MAXIMUM_PORT) {
            throw Exceptions.newIllegalArgumentException("Invalid port: {0}", port);
        }

        return createMac(key).doFinal(new byte[]{(byte) port});
    }

    private static @NotNull Mac createMac(byte @NotNull [] key) {
        try {
            Mac mac = Mac.getInstance(MAC_ALGORITHM);

            mac.init(new SecretKeySpec(key, MAC_ALGORITHM));

            return mac;
        } catch (GeneralSecurityException exception) {
            throw Exceptions.newIllegalStateException(exception, "The platform has no {0}: {1}", MAC_ALGORITHM, exception.getMessage());
        }
    }


    private final @NotNull DatagramLink<A> link;
    private final @NotNull Mac mac;

    private final @NotNull ByteBuffer sendBuffer;
    private final byte @NotNull [] macBytes;

    private int droppedCount;

    /**
     * Creates an {@link AuthenticatedDatagramLink} instance on one port of a network, which tags under the port's own key.
     *
     * @param link the wrapped link, the network's port, which the wrapper closes
     * @param key  the room key, {@value #KEY_LENGTH} bytes
     * @param port the port number, {@code 0} to {@value DatagramPorts#MAXIMUM_PORT}
     * @throws IllegalArgumentException if the key is not {@value #KEY_LENGTH} bytes long, the port is out of range or the link's datagrams have no room for a tag
     */
    public AuthenticatedDatagramLink(@NotNull DatagramLink<A> link, byte @NotNull [] key, int port) {
        this(link, createPortKey(key, port));
    }

    /**
     * Creates an {@link AuthenticatedDatagramLink} instance that tags under the key itself.
     *
     * @param link the wrapped link, which the wrapper closes
     * @param key  the room key, {@value #KEY_LENGTH} bytes
     * @throws IllegalArgumentException if the key is not {@value #KEY_LENGTH} bytes long or the link's datagrams have no room for a tag
     */
    public AuthenticatedDatagramLink(@NotNull DatagramLink<A> link, byte @NotNull [] key) {
        if (key.length != KEY_LENGTH) {
            throw Exceptions.newIllegalArgumentException("Invalid room key length: {0}", key.length);
        }

        if (link.getMaximumDatagramLength() <= TAG_LENGTH) {
            throw Exceptions.newIllegalArgumentException("The link carries at most {0} bytes, too few for a tag.", link.getMaximumDatagramLength());
        }

        this.link = link;
        this.mac  = createMac(key);

        this.sendBuffer = ByteBuffer.allocate(link.getMaximumDatagramLength());
        this.macBytes   = new byte[MAC_LENGTH];

        this.droppedCount = 0;
    }

    /**
     * @return the longest datagram the link carries, in bytes: the wrapped link's less the tag
     */
    @Override
    public int getMaximumDatagramLength() {
        return this.link.getMaximumDatagramLength() - TAG_LENGTH;
    }

    /**
     * @return the received datagrams dropped so far for a missing or wrong tag
     */
    public int getDroppedCount() {
        return this.droppedCount;
    }


    /**
     * Sends one datagram with its tag through the wrapped link.
     *
     * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
     * @param target   the receiver's address
     * @throws IOException              if the link is closed or the datagram cannot be sent
     * @throws IllegalArgumentException if the datagram is longer than {@link #getMaximumDatagramLength()}
     */
    @Override
    public void send(@NotNull ByteBuffer datagram, @NotNull A target) throws IOException {
        ByteBuffer buffer = this.sendBuffer;
        int length = datagram.remaining();

        if (length > this.getMaximumDatagramLength()) {
            throw Exceptions.newIllegalArgumentException("Datagram of {0} bytes, longer than {1}.", length, this.getMaximumDatagramLength());
        }

        buffer.clear();
        buffer.put(datagram);

        this.mac.update(buffer.array(), 0, length);
        this.finishMac();
        buffer.put(this.macBytes, 0, TAG_LENGTH);

        buffer.flip();
        this.link.send(buffer, target);
    }

    /**
     * Receives the next waiting datagram whose tag matches into the buffer, from its position, without its tag; datagrams with a missing or
     * wrong tag are dropped. Returns at once when none is waiting.
     *
     * @param buffer the buffer that receives the datagram
     * @return the sender's address, or {@code null} if no datagram with a matching tag is waiting
     * @throws IOException if the link is closed
     */
    @Override
    public @Nullable A receive(@NotNull ByteBuffer buffer) throws IOException {
        int start = buffer.position();
        int limit = buffer.limit();
        A sender = this.link.receive(buffer);

        while (sender != null) {
            int tagStart = buffer.position() - TAG_LENGTH;

            if (tagStart >= start && this.matchesTag(buffer, start, tagStart, limit)) {
                buffer.position(tagStart);

                return sender;
            }

            this.droppedCount++;
            buffer.position(start);
            sender = this.link.receive(buffer);
        }

        return null;
    }

    /**
     * Compares a received datagram's tag with the tag of its bytes, in a time that does not depend on where they differ.
     *
     * @param buffer   the buffer that holds the datagram
     * @param start    the datagram's first byte
     * @param tagStart the tag's first byte
     * @param limit    the buffer's limit, restored afterwards
     * @return {@code true} if the tags are equal, {@code false} otherwise
     */
    private boolean matchesTag(@NotNull ByteBuffer buffer, int start, int tagStart, int limit) {
        int difference = 0;

        buffer.limit(tagStart).position(start);
        this.mac.update(buffer);
        buffer.limit(limit);
        this.finishMac();

        for (int index = 0; index < TAG_LENGTH; index++) {
            difference |= this.macBytes[index] ^ buffer.get(tagStart + index);
        }

        return difference == 0;
    }

    /**
     * Finishes the MAC of the bytes given so far into the MAC bytes and resets it for the next datagram.
     */
    private void finishMac() {
        try {
            this.mac.doFinal(this.macBytes, 0);
        } catch (ShortBufferException exception) {
            throw Exceptions.newIllegalStateException(exception, "The MAC is longer than {0} bytes.", MAC_LENGTH);
        }
    }


    /**
     * Closes the link by closing the wrapped link; it receives and sends nothing afterwards.
     *
     * @throws IOException if the link cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.link.close();
    }
}

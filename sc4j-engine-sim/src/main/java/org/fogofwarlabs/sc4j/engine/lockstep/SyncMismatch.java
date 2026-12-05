package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.util.HexFormat;

/**
 * Holds what a {@link SyncCheck} found when a participant's sync value did not match the local simulation: the participant, the tick the
 * value belongs to, the checked payloads as bytes (the local and the received one, as far as they exist), and a description. The engine
 * check compares state hashes ({@link StateHashCheck}), whose payload is the hash as {@value Long#BYTES} big-endian bytes; a mod with its own
 * sync format reports its own payloads (a checksum record) the same way, so that its {@link DesyncListener} can compare them, log them or dump
 * its own diagnostics of the tick.
 * <p>
 * A mismatch is immutable: it keeps copies of the payloads and hands out copies.
 */
public final class SyncMismatch {
    /**
     * The tick of a mismatch whose sync value names none, below every tick.
     */
    public static final int NO_TICK = -1;

    /**
     * The payload of a value that does not exist.
     */
    private static final byte @NotNull [] NO_PAYLOAD = new byte[0];
    private static final @NotNull HexFormat HEX = HexFormat.of();

    /**
     * Says what did not match.
     */
    public enum Kind {
        /**
         * The received value differs from the local value of its tick.
         */
        DIFFERENT_VALUE,
        /**
         * The received value belongs to a tick whose local value is no longer or not yet kept.
         */
        NO_LOCAL_VALUE,
        /**
         * The received sync value could not be read.
         */
        UNREADABLE_VALUE
    }

    /**
     * Creates a {@link SyncMismatch} instance of a received value that differs from the local value of its tick, both single numbers such as
     * state hashes, each carried as {@value Long#BYTES} big-endian bytes.
     *
     * @param peer          the participant whose value did not match
     * @param tick          the tick the values belong to
     * @param localValue    the local value of the tick
     * @param receivedValue the received value
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofDifferentValue(@NotNull LockstepPeer peer, int tick, long localValue, long receivedValue) {
        return ofDifferentValue(peer, tick, toPayload(localValue), toPayload(receivedValue));
    }

    /**
     * Creates a {@link SyncMismatch} instance of a received payload that differs from the local payload of its tick.
     *
     * @param peer            the participant whose value did not match
     * @param tick            the tick the payloads belong to
     * @param localPayload    the local payload of the tick, copied
     * @param receivedPayload the received payload, copied
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofDifferentValue(@NotNull LockstepPeer peer, int tick,
                                                         byte @NotNull [] localPayload, byte @NotNull [] receivedPayload) {
        return new SyncMismatch(Kind.DIFFERENT_VALUE, peer, tick, localPayload.clone(), receivedPayload.clone(),
                                "tick " + tick + ": " + peer + " sent " + HEX.formatHex(receivedPayload) + ", local " + HEX.formatHex(localPayload));
    }

    /**
     * Creates a {@link SyncMismatch} instance of a received value whose tick has no local value kept, a single number such as a state hash
     * carried as {@value Long#BYTES} big-endian bytes.
     *
     * @param peer          the participant whose value did not match
     * @param tick          the tick the received value belongs to
     * @param receivedValue the received value
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofNoLocalValue(@NotNull LockstepPeer peer, int tick, long receivedValue) {
        return ofNoLocalValue(peer, tick, toPayload(receivedValue));
    }

    /**
     * Creates a {@link SyncMismatch} instance of a received payload whose tick has no local payload kept.
     *
     * @param peer            the participant whose value did not match
     * @param tick            the tick the received payload belongs to
     * @param receivedPayload the received payload, copied
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofNoLocalValue(@NotNull LockstepPeer peer, int tick, byte @NotNull [] receivedPayload) {
        return new SyncMismatch(Kind.NO_LOCAL_VALUE, peer, tick, NO_PAYLOAD, receivedPayload.clone(),
                                "tick " + tick + ": " + peer + " sent " + HEX.formatHex(receivedPayload) + ", no local value");
    }

    /**
     * Creates a {@link SyncMismatch} instance of a sync value that could not be read, without its bytes.
     *
     * @param peer   the participant whose value could not be read
     * @param reason why the value could not be read
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofUnreadableValue(@NotNull LockstepPeer peer, @NotNull String reason) {
        return ofUnreadableValue(peer, NO_PAYLOAD, reason);
    }

    /**
     * Creates a {@link SyncMismatch} instance of a sync value that could not be read, with the received bytes that could not be read, so that
     * a listener can dump them.
     *
     * @param peer            the participant whose value could not be read
     * @param receivedPayload the received bytes, copied
     * @param reason          why the value could not be read
     * @return the created {@link SyncMismatch} instance
     */
    public static @NotNull SyncMismatch ofUnreadableValue(@NotNull LockstepPeer peer, byte @NotNull [] receivedPayload, @NotNull String reason) {
        return new SyncMismatch(Kind.UNREADABLE_VALUE, peer, NO_TICK, NO_PAYLOAD, receivedPayload.clone(), peer + ": " + reason);
    }

    private static byte @NotNull [] toPayload(long value) {
        return ByteBuffer.allocate(Long.BYTES).putLong(value).array();
    }


    private final @NotNull Kind kind;
    private final @NotNull LockstepPeer peer;
    private final int tick;

    private final byte @NotNull [] localPayload;
    private final byte @NotNull [] receivedPayload;

    private final @NotNull String description;

    private SyncMismatch(@NotNull Kind kind, @NotNull LockstepPeer peer, int tick,
                         byte @NotNull [] localPayload, byte @NotNull [] receivedPayload, @NotNull String description) {
        this.kind = kind;
        this.peer = peer;
        this.tick = tick;

        this.localPayload    = localPayload;
        this.receivedPayload = receivedPayload;

        this.description = description;
    }

    /**
     * @return what did not match
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the participant whose sync value did not match
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the tick the sync values belong to, {@link #NO_TICK} for an unreadable value
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return {@code true} if the local value of the tick is known ({@link Kind#DIFFERENT_VALUE}), {@code false} otherwise
     */
    public boolean hasLocalValue() {
        return this.kind == Kind.DIFFERENT_VALUE;
    }

    /**
     * @return a copy of the local payload of the tick (the local state hash or the mod's sync value), empty without a local value
     */
    public byte @NotNull [] getLocalPayload() {
        return this.localPayload.clone();
    }

    /**
     * @return {@code true} if the received value was read, {@code false} for an unreadable value
     */
    public boolean hasReceivedValue() {
        return this.kind != Kind.UNREADABLE_VALUE;
    }

    /**
     * @return a copy of the received payload (the participant's state hash or the mod's sync value); for an unreadable value the bytes that could not be read if the check kept them, else empty
     */
    public byte @NotNull [] getReceivedPayload() {
        return this.receivedPayload.clone();
    }

    /**
     * @return the description of the mismatch, for logs: the payloads in hexadecimal, or why the value could not be read
     */
    public @NotNull String getDescription() {
        return this.description;
    }


    /**
     * @return the description, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "SyncMismatch[" + this.description + "]";
    }
}

package org.fogofwarlabs.sc4j.engine.entity;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names one entity of a pool as it was when the reference was made: its slot and the slot's generation. A reference kept after the entity
 * was freed, or after its slot was reused, resolves to nothing ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#resolve}).
 * References compare by value; the entity type is a compile-time tag.
 * <p>
 * Commands, events and other APIs that outlive a tick name entities by reference. The {@code long} form ({@link #encode()},
 * {@link #decode(long)}) is the one wire and storage encoding of references, in command codecs, reference columns, state hashes, snapshots,
 * replays and saved games: the low {@code 32} bits hold the slot index and the high {@code 32} bits the generation; {@link #NONE} encodes no
 * reference. The slot index is the slot's position in its pool, {@code 1} up to the capacity: the entity index in a one-based pool, the entity
 * index plus one in a zero-based pool.
 *
 * @param <E> the entity type
 */
public final class EntityRef<E extends Entity> {
    /**
     * The encoded value of no reference; slot indices start at {@code 1}.
     */
    public static final long NONE = 0L;

    /**
     * The largest slot index: an index fits the {@code 32} index bits of an encoded reference as a positive {@code int}.
     */
    public static final int MAXIMUM_SLOT_INDEX = Integer.MAX_VALUE;

    /**
     * The number of low bits of an encoded reference that hold the slot index.
     */
    private static final int INDEX_BITS = Integer.SIZE;
    /**
     * The mask of the slot index bits of an encoded reference.
     */
    private static final long INDEX_MASK = 0xFFFF_FFFFL;

    /**
     * Decodes a reference from its {@code long} form.
     *
     * @param <E>     the entity type
     * @param encoded the encoded reference, {@link #NONE} for none
     * @return the reference, or {@code null} for {@link #NONE}
     */
    public static <E extends Entity> @Nullable EntityRef<E> decode(long encoded) {
        return encoded == NONE ? null : new EntityRef<>(decodeSlotIndex(encoded), decodeGeneration(encoded));
    }

    /**
     * Encodes an optional reference in its {@code long} form.
     *
     * @param reference the reference, or {@code null} for none
     * @return the encoded reference, {@link #NONE} for none
     */
    public static long encode(@Nullable EntityRef<?> reference) {
        return reference != null ? reference.encode() : NONE;
    }

    /**
     * Encodes a slot index and a generation in the {@code long} form of a reference, without creating the reference.
     *
     * @param slotIndex  the slot index, {@code 1} up to {@link #MAXIMUM_SLOT_INDEX}
     * @param generation the generation, all {@code 32} bits
     * @return the encoded reference
     */
    public static long encode(int slotIndex, int generation) {
        return (slotIndex & INDEX_MASK) | ((long) generation << INDEX_BITS);
    }

    /**
     * Returns the slot index of an encoded reference.
     *
     * @param encoded the encoded reference
     * @return the slot index, {@code 0} for {@link #NONE}
     */
    public static int decodeSlotIndex(long encoded) {
        return (int) (encoded & INDEX_MASK);
    }

    /**
     * Returns the generation of an encoded reference.
     *
     * @param encoded the encoded reference
     * @return the generation
     */
    public static int decodeGeneration(long encoded) {
        return (int) (encoded >>> INDEX_BITS);
    }


    private final int slotIndex;
    private final int generation;

    /**
     * Creates an {@link EntityRef} instance.
     *
     * @param slotIndex  the slot index, {@code 1} up to {@link #MAXIMUM_SLOT_INDEX}
     * @param generation the generation of the slot, all {@code 32} bits
     */
    public EntityRef(int slotIndex, int generation) {
        this.slotIndex  = slotIndex;
        this.generation = generation;
    }

    /**
     * @return the slot index of the entity
     */
    public int getSlotIndex() {
        return this.slotIndex;
    }

    /**
     * @return the generation of the slot when the reference was made
     */
    public int getGeneration() {
        return this.generation;
    }


    /**
     * @return the {@code long} form of the reference
     */
    public long encode() {
        return encode(this.slotIndex, this.generation);
    }

    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is a reference to the same slot and generation, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof EntityRef<?> reference && this.slotIndex == reference.slotIndex && this.generation == reference.generation;
    }

    /**
     * @return the hash of the {@code long} form of the reference
     */
    @Override
    public int hashCode() {
        return Long.hashCode(this.encode());
    }

    /**
     * @return the slot index and generation, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "#" + this.slotIndex + "/" + this.generation;
    }
}

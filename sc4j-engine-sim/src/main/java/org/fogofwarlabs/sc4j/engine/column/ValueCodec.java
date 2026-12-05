package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Mixes an immutable value object into the state hash and writes it to the state snapshot and back, for a {@link ValueColumn}. The owner of a
 * value type declares its codec once, as a constant; a mod's own value type supplies its own codec.
 * <p>
 * Determinism contract: {@link #contributeStateHash} mixes the same values on every machine for equal values: plain numbers, flags and content
 * types through {@code ContentType.hashOf}, never {@code hashCode()} of an enum constant, an object identity or a lookup key.
 * {@link #readValue} reads back what {@link #writeValue} wrote, a value equal in every part the hash mixes.
 *
 * @param <V> the value type, immutable
 */
public interface ValueCodec<V> {
    /**
     * Mixes a value into the hash.
     *
     * @param hash  the hash being computed
     * @param value the value
     */
    void contributeStateHash(@NotNull StateHash hash, @NotNull V value);

    /**
     * Writes a value to the snapshot.
     *
     * @param writer the writer of the snapshot
     * @param value  the value
     * @throws IllegalArgumentException if the value names a content type that is not registered in the content of the game
     */
    void writeValue(@NotNull StateSnapshotWriter writer, @NotNull V value);

    /**
     * Reads a value back from the snapshot.
     *
     * @param reader the reader of the snapshot
     * @return the value
     * @throws IOException if the snapshot ends early or holds no value of the type
     */
    @NotNull V readValue(@NotNull StateSnapshotReader reader) throws IOException;
}

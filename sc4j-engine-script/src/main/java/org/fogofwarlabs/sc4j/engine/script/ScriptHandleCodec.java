package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Writes the host objects of a handle pool ({@link ScriptHandles}) into a state snapshot and reads them back as the objects of the reading
 * game, such as an entity as its pool slot.
 *
 * @param <T> the type of the host objects
 */
public interface ScriptHandleCodec<T> {
    /**
     * Tests whether {@link #writeObject} reads only the object, so that a machine with a handle pool of this codec can write its state
     * concurrently with other parts of its game ({@link ScriptMachine#canCaptureConcurrently()}).
     *
     * @return {@code true} if writing an object reads only the object, {@code false} otherwise
     * @implSpec {@code false}.
     */
    default boolean canCaptureConcurrently() {
        return false;
    }

    /**
     * Writes a reference to a host object.
     *
     * @param writer the writer of the snapshot
     * @param object the host object
     */
    void writeObject(@NotNull StateSnapshotWriter writer, @NotNull T object);

    /**
     * Reads a reference that {@link #writeObject} wrote.
     *
     * @param reader the reader of the snapshot
     * @return the host object of the reading game
     * @throws IOException if the snapshot ends early or the reference names no object of the reading game
     */
    @NotNull T readObject(@NotNull StateSnapshotReader reader) throws IOException;
}

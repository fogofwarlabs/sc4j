package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

/**
 * Tests a handle pool alone: the handles of added and removed objects, the reuse and retirement of slots, and restored states.
 */
final class ScriptHandlesTest {
    private static final int SLOT_MASK = (1 << 20) - 1;
    private static final int GENERATION_COUNT = 1 << 11;

    /**
     * Refuses every snapshot.
     */
    private static final class RefusingCodec implements ScriptHandleCodec<Object> {
        /**
         * Writes a reference to a host object.
         *
         * @param writer the writer of the snapshot
         * @param object the host object
         */
        @Override
        public void writeObject(@NotNull StateSnapshotWriter writer, @NotNull Object object) {
            throw Exceptions.newUnsupportedOperationException("The pool tests write no snapshot");
        }

        /**
         * Reads a reference that {@link #writeObject} wrote.
         *
         * @param reader the reader of the snapshot
         * @return the host object of the reading game
         */
        @Override
        public @NotNull Object readObject(@NotNull StateSnapshotReader reader) {
            throw Exceptions.newUnsupportedOperationException("The pool tests read no snapshot");
        }
    }

    private static @NotNull ScriptHandles<Object> createHandles() {
        return new ScriptHandles<>(new RefusingCodec());
    }

    private static long computeStateHash(@NotNull ScriptHandles<?> handles) {
        StateHash hash = new StateHash();

        handles.contributeStateHash(hash);

        return hash.getValue();
    }


    @Test
    void object_keeps_one_handle_while_it_stays() {
        ScriptHandles<Object> handles = createHandles();
        Object object = new Object();

        int handle = handles.addObject(object);

        Assertions.assertTrue(handle > ScriptHandles.NO_HANDLE);
        Assertions.assertEquals(handle, handles.addObject(object));
        Assertions.assertEquals(handle, handles.findHandle(object));
        Assertions.assertSame(object, handles.findObject(handle));
        Assertions.assertEquals(1, handles.getCount());
        Assertions.assertNull(handles.findObject(ScriptHandles.NO_HANDLE));
        Assertions.assertNull(handles.findObject(-handle));
        Assertions.assertNull(handles.findObject(handle + 1));
    }

    @Test
    void removed_object_handle_finds_nothing_after_reuse() {
        ScriptHandles<Object> handles = createHandles();
        Object first = new Object();
        Object second = new Object();

        int firstHandle = handles.addObject(first);

        Assertions.assertTrue(handles.removeObject(first));
        Assertions.assertFalse(handles.removeObject(first));
        Assertions.assertNull(handles.findObject(firstHandle));
        Assertions.assertEquals(ScriptHandles.NO_HANDLE, handles.findHandle(first));

        int secondHandle = handles.addObject(second);

        Assertions.assertNotEquals(firstHandle, secondHandle);
        Assertions.assertNull(handles.findObject(firstHandle));
        Assertions.assertSame(second, handles.findObject(secondHandle));
    }

    @Test
    void slot_is_retired_after_its_last_generation() {
        ScriptHandles<Object> handles = createHandles();
        Set<Integer> usedHandles = new HashSet<>();

        for (int index = 0; index < GENERATION_COUNT; index++) {
            Object object = new Object();

            usedHandles.add(handles.addObject(object));
            handles.removeObject(object);
        }

        int usedSlot = usedHandles.iterator().next() & SLOT_MASK;

        ScriptHandles.State state = new ScriptHandles.State();

        handles.captureState(state);
        handles.restoreState(state);

        Object later = new Object();
        int laterHandle = handles.addObject(later);

        Assertions.assertEquals(GENERATION_COUNT, usedHandles.size());
        Assertions.assertEquals(1, usedHandles.stream().map(handle -> handle & SLOT_MASK).distinct().count());
        Assertions.assertNotEquals(usedSlot, laterHandle & SLOT_MASK);

        for (int handle : usedHandles) {
            Assertions.assertNull(handles.findObject(handle));
        }

        Assertions.assertSame(later, handles.findObject(laterHandle));
    }

    @Test
    void free_slots_are_reused_last_freed_first() {
        ScriptHandles<Object> handles = createHandles();
        Object[] objects = {new Object(), new Object(), new Object()};
        int[] slotHandles = new int[objects.length];

        for (int index = 0; index < objects.length; index++) {
            slotHandles[index] = handles.addObject(objects[index]);
        }

        handles.removeObject(objects[0]);
        handles.removeObject(objects[2]);

        int reusedLast = handles.addObject(new Object());
        int reusedFirst = handles.addObject(new Object());

        Assertions.assertEquals(slotHandles[2] & SLOT_MASK, reusedLast & SLOT_MASK);
        Assertions.assertEquals(slotHandles[0] & SLOT_MASK, reusedFirst & SLOT_MASK);
    }

    @Test
    void restored_state_gives_the_same_handles() {
        ScriptHandles<Object> handles = createHandles();
        Object kept = new Object();
        Object removed = new Object();

        handles.addObject(kept);
        handles.addObject(removed);
        handles.removeObject(removed);

        ScriptHandles.State state = new ScriptHandles.State();

        handles.captureState(state);

        long stateHash = computeStateHash(handles);
        int nextHandle = handles.addObject(new Object());

        for (int index = 0; index < 40; index++) {
            Object object = new Object();

            handles.addObject(object);
            handles.removeObject(object);
        }

        handles.removeObject(kept);
        handles.restoreState(state);

        Assertions.assertEquals(stateHash, computeStateHash(handles));
        Assertions.assertEquals(1, handles.getCount());
        Assertions.assertSame(kept, handles.findObject(handles.findHandle(kept)));
        Assertions.assertEquals(nextHandle, handles.addObject(new Object()));
    }
}

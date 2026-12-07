package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the state of a machine between two calls, in memory: the linear memory of its code above the stack of the Wasm code (the whole script
 * heap; the stack holds nothing between calls), the stack pointer, the state of its own random generator, the number of its host functions
 * and the slots of its handle pools ({@link ScriptMachine#captureSnapshot}).
 * A machine restores it ({@link ScriptMachine#restoreSnapshot}) and then runs every later call as the captured machine did; so does another
 * machine of the same runtime with the same settings, the same host functions and the same handle pools, defined in the same order.
 * <p>
 * A snapshot holds the host objects of the handle pools as references: it serves a rollback inside one process. A state snapshot of a game
 * holds a machine through {@link ScriptMachine#writeSnapshot}. A capture into an existing snapshot reuses its buffers.
 */
public final class ScriptSnapshot {
    byte @NotNull [] memory;
    int memoryStart;
    int memorySize;
    int stackPointer;
    boolean debuggable;

    long randomState;

    int functionCount;
    final @NotNull List<ScriptHandles.@NotNull State> handleStates;

    /**
     * Creates an empty {@link ScriptSnapshot} instance, which a capture fills ({@link ScriptMachine#captureSnapshot(ScriptSnapshot)}).
     */
    public ScriptSnapshot() {
        this.memory       = new byte[0];
        this.memoryStart  = 0;
        this.memorySize   = 0;
        this.stackPointer = 0;
        this.debuggable   = false;

        this.randomState = 0;

        this.functionCount = 0;
        this.handleStates  = new ArrayList<>();
    }

    /**
     * @return {@code true} if a capture filled the snapshot, {@code false} if it is empty
     */
    public boolean isCaptured() {
        return this.memorySize > 0;
    }

    /**
     * @return the size of the captured linear memory in bytes, {@code 0} for an empty snapshot
     */
    public int getMemorySize() {
        return this.memorySize;
    }
}

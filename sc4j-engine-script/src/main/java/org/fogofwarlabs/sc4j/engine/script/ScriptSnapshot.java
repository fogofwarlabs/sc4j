package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.engine.random.RandomState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the state of a machine between two calls in memory, for a machine kept outside a game: the linear memory of its code above the stack of
 * the Wasm code (the whole script heap; the stack holds nothing between calls), the stack pointer, the state of its own random generator, the
 * number of its host functions and the slots of its handle pools. A machine that is part of a game rolls back with the game's state snapshot
 * instead ({@link ScriptMachine#writeSnapshot}, {@link ScriptMachine#readSnapshot}).
 * <p>
 * A restore ({@link #restore}) makes the machine run every later call as the captured machine did; so does a restore into another machine of
 * the same runtime with the same settings, the same host functions and the same handle pools, defined in the same order. A snapshot holds the
 * host objects of the handle pools as references: it serves a rollback inside one process. A capture overwrites the previous one and reuses
 * its buffers. A snapshot is mutable and not thread-safe.
 */
public final class ScriptSnapshot {
    byte @NotNull [] memory;
    int memoryStart;
    int memorySize;
    int stackPointer;
    boolean debuggable;

    @Nullable RandomState randomState;

    int functionCount;
    final @NotNull List<ScriptHandles.@NotNull State> handleStates;

    /**
     * Creates an empty {@link ScriptSnapshot} instance, which a capture fills ({@link #capture}).
     */
    public ScriptSnapshot() {
        this.memory       = new byte[0];
        this.memoryStart  = 0;
        this.memorySize   = 0;
        this.stackPointer = 0;
        this.debuggable   = false;

        this.randomState = null;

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
    public long getMemorySize() {
        return this.memorySize;
    }


    /**
     * Captures the state of a machine, replacing what the snapshot held.
     *
     * @param machine the machine
     * @throws IllegalStateException if the machine is closed, runs a call or waits for a restored snapshot
     */
    public void capture(@NotNull ScriptMachine machine) {
        machine.captureSnapshot(this);
    }

    /**
     * Restores the captured state into a machine: the captured machine or another one with the same settings, host functions and handle pools.
     * Afterwards the machine takes calls again and has no recovery point.
     *
     * @param machine the machine
     * @throws IllegalArgumentException if the snapshot is empty, or its build, random generator, host functions or handle pools do not fit the machine
     * @throws IllegalStateException    if the machine is closed or runs a call
     */
    public void restore(@NotNull ScriptMachine machine) {
        machine.restoreSnapshot(this);
    }
}

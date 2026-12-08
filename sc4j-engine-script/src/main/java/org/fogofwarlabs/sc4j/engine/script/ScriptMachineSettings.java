package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the settings of a script machine ({@link ScriptRuntime#createMachine}): the seed of its script context, the memory limit of its
 * scripts, the clock and the random generator they see, whether the machine marks a recovery point before every call, and whether it runs
 * the debug build with a {@link ScriptDebugger}.
 */
public final class ScriptMachineSettings {
    /**
     * The memory limit of the scripts in bytes when the owner sets none.
     */
    public static final long DEFAULT_MEMORY_LIMIT = 64L * 1024 * 1024;
    /**
     * The largest memory limit of the scripts in bytes; the linear memory of a machine never grows past 256 MiB.
     */
    public static final long MAXIMUM_MEMORY_LIMIT = 192L * 1024 * 1024;

    /**
     * Builds {@link ScriptMachineSettings} instances. The defaults: a memory limit of {@value #DEFAULT_MEMORY_LIMIT} bytes, a clock at
     * 1970-01-01T00:00:00Z, the machine's own random generator, a recovery point before every call, and the release build. Machines that must
     * agree, such as those of the peers of one game, use the same settings: the same seed, a clock and a random generator derived from the game
     * state, and the same build.
     */
    public static final class Builder {
        private final long seed;

        private long memoryLimit;

        private @NotNull ScriptClock clock;
        private @Nullable DeterministicRandom random;

        private boolean recoveryPointPerCall;
        private boolean debuggable;

        /**
         * Creates a {@link Builder} instance with the default settings.
         *
         * @param seed the seed of the script context (its random state and hash seed) and of the machine's own random generator, the same on machines that must agree
         */
        public Builder(long seed) {
            this.seed = seed;

            this.memoryLimit = DEFAULT_MEMORY_LIMIT;

            this.clock  = () -> 0L;
            this.random = null;

            this.recoveryPointPerCall = true;
            this.debuggable           = false;
        }

        /**
         * Sets the memory limit of the scripts; an allocation past it ends the script with an error that it cannot catch
         * ({@link ScriptMemoryException}).
         *
         * @param memoryLimit the limit in bytes, {@code 1} up to {@value #MAXIMUM_MEMORY_LIMIT}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the limit is out of range
         */
        public @NotNull Builder setMemoryLimit(long memoryLimit) {
            if (memoryLimit < 1 || memoryLimit > MAXIMUM_MEMORY_LIMIT) {
                throw Exceptions.newIllegalArgumentException("The memory limit {0} is out of 1..{1}", memoryLimit, MAXIMUM_MEMORY_LIMIT);
            }

            this.memoryLimit = memoryLimit;

            return this;
        }

        /**
         * Sets the clock of {@code Date}.
         *
         * @param clock the clock
         * @return this instance for chaining
         */
        public @NotNull Builder setClock(@NotNull ScriptClock clock) {
            this.clock = clock;

            return this;
        }

        /**
         * Sets the random generator of {@code Math.random()}, whose state its owner keeps, such as the generator of a game, which the game's
         * state snapshots and state hash hold. Each {@code Math.random()} takes the high bits of as many draws as make 52 bits, two of the
         * engine's standard generator; a draw that the generator refuses, such as one outside its active range, traps the calling code.
         * Without one the machine draws from its own active generator, the engine's standard {@link PcgRandom} seeded with the seed, whose state
         * the machine's snapshots, state snapshot and state hash hold.
         *
         * @param random the random generator, or {@code null} for the machine's own
         * @return this instance for chaining
         */
        public @NotNull Builder setRandom(@Nullable DeterministicRandom random) {
            this.random = random;

            return this;
        }

        /**
         * Sets whether the machine marks its recovery point before every call from outside ({@link ScriptMachine#markRecoveryPoint()}), so that
         * a trap returns it to the state before the call. An owner that marks its own points, such as one per game tick, turns it off and
         * saves the copy of the memory per call.
         *
         * @param recoveryPointPerCall {@code true} to mark a recovery point before every call
         * @return this instance for chaining
         */
        public @NotNull Builder setRecoveryPointPerCall(boolean recoveryPointPerCall) {
            this.recoveryPointPerCall = recoveryPointPerCall;

            return this;
        }

        /**
         * Sets whether the machine runs the debug build of QuickJS and has a {@link ScriptDebugger} ({@link ScriptMachine#findDebugger()}).
         * The debug build runs the same scripts with the same results, but its memory, fuel and state hash differ from those of the release
         * build, so machines that must agree use the same build.
         *
         * @param debuggable {@code true} for the debug build
         * @return this instance for chaining
         */
        public @NotNull Builder setDebuggable(boolean debuggable) {
            this.debuggable = debuggable;

            return this;
        }

        /**
         * Builds a {@link ScriptMachineSettings} instance with the settings of this builder.
         *
         * @return the built {@link ScriptMachineSettings} instance
         */
        public @NotNull ScriptMachineSettings build() {
            return new ScriptMachineSettings(this.seed, this.memoryLimit, this.clock, this.random, this.recoveryPointPerCall, this.debuggable);
        }
    }


    private final long seed;

    private final long memoryLimit;

    private final @NotNull ScriptClock clock;
    private final @Nullable DeterministicRandom random;

    private final boolean recoveryPointPerCall;
    private final boolean debuggable;

    private ScriptMachineSettings(long seed, long memoryLimit, @NotNull ScriptClock clock, @Nullable DeterministicRandom random,
                                  boolean recoveryPointPerCall, boolean debuggable) {
        this.seed = seed;

        this.memoryLimit = memoryLimit;

        this.clock  = clock;
        this.random = random;

        this.recoveryPointPerCall = recoveryPointPerCall;
        this.debuggable           = debuggable;
    }

    /**
     * @return the seed of the script context and of the machine's own random generator
     */
    public long getSeed() {
        return this.seed;
    }

    /**
     * @return the memory limit of the scripts in bytes
     */
    public long getMemoryLimit() {
        return this.memoryLimit;
    }

    /**
     * @return the clock of {@code Date}
     */
    public @NotNull ScriptClock getClock() {
        return this.clock;
    }

    /**
     * @return the random generator of {@code Math.random()}, or {@code null} for the machine's own
     */
    public @Nullable DeterministicRandom getRandom() {
        return this.random;
    }

    /**
     * @return {@code true} if the machine marks its recovery point before every call from outside, {@code false} if its owner marks them
     */
    public boolean isRecoveryPointPerCall() {
        return this.recoveryPointPerCall;
    }

    /**
     * @return {@code true} if the machine runs the debug build and has a {@link ScriptDebugger}, {@code false} if it runs the release build
     */
    public boolean isDebuggable() {
        return this.debuggable;
    }
}

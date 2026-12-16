package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Keeps the hash of each part of a game's shared state hash alone, taken in the last state hash pass that hashed the shared parts, so the
 * shared state hash breakdown of the same state names them without hashing them again ({@link Game#computeSharedStateHashBreakdown(long)}).
 * <p>
 * The shared pass keeps its parts, and so does the full pass of a game without machine state ({@link #hasMachineState()}), which hashes the
 * same parts. A pass records each part it ends ({@link #endPart}) in a kept part of its own place, which the first keeping pass that ends a part
 * there creates and every later pass reuses, so only the first keeping passes allocate. The recorder is not thread-safe.
 */
final class StateHashPartsRecorder {
    /**
     * One part of the shared state hash: its name, its contributor and the hash the last keeping pass took of it alone.
     */
    static final class KeptPart {
        private @NotNull String name;
        private @NotNull StateHashContributor contributor;
        private long hash;

        private KeptPart(@NotNull String name, @NotNull StateHashContributor contributor, long hash) {
            this.name        = name;
            this.contributor = contributor;
            this.hash        = hash;
        }

        /**
         * @return the name of the part
         */
        @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the contributor of the part's values
         */
        @NotNull StateHashContributor getContributor() {
            return this.contributor;
        }

        /**
         * @return the hash of the part alone
         */
        long getHash() {
            return this.hash;
        }

        /**
         * Sets what a pass took of the part.
         */
        private void set(@NotNull String name, @NotNull StateHashContributor contributor, long hash) {
            this.name        = name;
            this.contributor = contributor;
            this.hash        = hash;
        }
    }

    private final @Nullable KeptPart @NotNull [] parts;

    private @NotNull StateScope keepingScope;

    private boolean recording;
    private int recordedCount;

    private int keptCount;
    private long keptHash;
    private boolean kept;

    /**
     * Creates a {@link StateHashPartsRecorder} instance of a game without machine state that keeps no pass yet.
     *
     * @param capacity the largest number of parts a pass that keeps its parts ends
     */
    StateHashPartsRecorder(int capacity) {
        this.parts = new KeptPart[capacity];

        this.keepingScope = StateScope.MACHINE;

        this.recording     = false;
        this.recordedCount = 0;

        this.keptCount = 0;
        this.keptHash  = 0L;
        this.kept      = false;
    }

    /**
     * @return {@code true} if the game holds machine state, so only its shared pass keeps the parts, {@code false} otherwise
     */
    boolean hasMachineState() {
        return this.keepingScope == StateScope.SHARED;
    }

    /**
     * @return the parts the last keeping pass kept, in its order, each one set, as a view that the next pass changes
     */
    @NotNull List<@NotNull KeptPart> getKeptParts() {
        return Arrays.asList(this.parts).subList(0, this.keptCount);
    }

    /**
     * Sets the widest scope of a pass that keeps its parts, which the game sets once its systems are attached ({@link Game#hasMachineState()}),
     * and drops the parts kept so far.
     *
     * @param scope {@link StateScope#SHARED} for a game with machine state, {@link StateScope#MACHINE} for a game without
     */
    void setKeepingScope(@NotNull StateScope scope) {
        this.keepingScope = scope;
        this.kept         = false;
    }


    /**
     * Starts a state hash pass of a scope; the pass records its parts if it hashes the shared parts.
     *
     * @param scope the scope of the pass, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     */
    void startPass(@NotNull StateScope scope) {
        this.recording     = scope.compareTo(this.keepingScope) <= 0;
        this.recordedCount = 0;
    }

    /**
     * Ends one part of the current pass, recording the hash of the part alone if the pass keeps its parts, and starts the hash of the next part.
     *
     * @param hash        the hash of the pass
     * @param name        the name of the part
     * @param contributor the contributor of the part's values
     */
    void endPart(@NotNull StateHash hash, @NotNull String name, @NotNull StateHashContributor contributor) {
        if (this.recording) {
            KeptPart part = this.parts[this.recordedCount];
            long partHash = hash.getPartValue();

            if (part == null) {
                this.parts[this.recordedCount] = new KeptPart(name, contributor, partHash);
            } else {
                part.set(name, contributor, partHash);
            }

            this.recordedCount++;
        }

        hash.startPart();
    }

    /**
     * Ends the current pass: a pass that records its parts keeps them with its state hash.
     *
     * @param hash the hash of the pass
     */
    void endPass(@NotNull StateHash hash) {
        if (this.recording) {
            this.keptCount = this.recordedCount;
            this.keptHash  = hash.getValue();
            this.kept      = true;
            this.recording = false;
        }
    }

    /**
     * Checks whether the last pass that kept its parts gave a shared state hash.
     *
     * @param sharedStateHash the shared state hash of the current state
     * @return {@code true} if the last pass that kept its parts gave the shared state hash, {@code false} if the parts need a pass again
     */
    boolean holds(long sharedStateHash) {
        return this.kept && this.keptHash == sharedStateHash;
    }
}

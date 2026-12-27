package org.fogofwarlabs.sc4j.engine.state;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a part of the simulation state that contributes to the state hashes.
 * <p>
 * A game mixes its own parts, its pools and the parts registered while its systems attach
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#addStateContributor}), in that order. It computes each state hash in one pass over its parts
 * with a scope: the shared state hash ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeSharedStateHash()}) in a {@link StateScope#SHARED}
 * pass, the full state hash ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeStateHash()}) in a {@link StateScope#MACHINE} pass. No pass
 * has the {@link StateScope#LOCAL} scope, as both hashes leave local state out. A contributor mixes all its state in the full pass; in the
 * shared pass it leaves out what it holds as machine state ({@link #hasMachineState()}), such as its {@link StateScope#MACHINE} columns. A part
 * whose whole state is machine state is registered with the {@link StateScope#MACHINE} scope and sees the full pass only.
 * <p>
 * Determinism contract: a contributor mixes the same values in the same order for the same state and scope, on every machine. It iterates
 * arrays and lists by index, never a hash-ordered collection, mixes no identity hash code and no clock, mixes a floating-point value only as its
 * raw bits ({@link StateHash#mixFloat}, {@link StateHash#mixFloats}), and changes no state.
 */
public interface StateHashContributor {
    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope);

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link org.fogofwarlabs.sc4j.engine.game.Game#hasMachineState()}). A part made of other contributors answers for them too.
     *
     * @return {@code true} if this part holds state its shared pass leaves out, {@code false} otherwise
     * @implSpec {@code false}.
     */
    default boolean hasMachineState() {
        return false;
    }
}

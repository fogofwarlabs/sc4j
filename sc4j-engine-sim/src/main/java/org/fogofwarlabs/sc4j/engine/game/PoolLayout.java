package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the pool of one entity kind per game ({@link GameDefinition.Builder#setPoolLayout}): it creates the entity factory and the slot policy
 * of each game's pool in place of those of the definition, for a game whose own memory rules fix the order of its slots. The factory and the
 * policy may keep per-game state. The layout also fixes the index base of the pool's entities ({@link #getIndexBase()}) and how the pool grows
 * ({@link #createGrowth}).
 * <p>
 * The game calls the layout while it is created, after its systems and before any system is attached: {@link #createFactory},
 * {@link #createPolicy} and {@link #createGrowth} once each, then {@link #onPoolCreated} with the created pool. The calls of one game get the same
 * context; per-game state they share lives in a system of that game ({@link SystemContext#require}).
 * <p>
 * Determinism contract: what the layout creates depends only on the context. It draws no random value and reads no game state; a growth it
 * creates may read the state of a system of its game when the pool grows.
 *
 * @param <E> the entity type of the kind
 */
public interface PoolLayout<E extends Entity> {
    /**
     * Returns the index of the first slot's entity of the pool: the entity indices run from it up to it plus the capacity minus one.
     * <p>
     * The default returns {@code 1}: a one-based pool.
     *
     * @return {@code 0} or {@code 1}
     */
    default int getIndexBase() {
        return 1;
    }


    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created factory
     */
    @NotNull EntityFactory<? extends E> createFactory(@NotNull SystemContext context);

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the created policy, used by this game's pool only
     */
    @NotNull SlotPolicy createPolicy(@NotNull SystemContext context);

    /**
     * Creates how the pool of one game grows while the game runs, from the pool capacity of the setup or the definition. The growth may read the
     * state of a system of that game when the pool grows.
     * <p>
     * The default returns {@link PoolGrowth#FIXED}: the pool never grows.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the growth, used by this game's pool only
     */
    default @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
        return PoolGrowth.FIXED;
    }


    /**
     * Called when the pool of one game is created, before any system is attached. The layout may hand the allocator to the part of its game that
     * restores or writes the slot state; the owner of the kind claims the same allocator ({@link Game#claimAllocator}).
     * <p>
     * The default does nothing.
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     */
    default void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<E> allocator) {
    }
}

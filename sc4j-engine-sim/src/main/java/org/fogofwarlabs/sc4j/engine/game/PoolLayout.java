package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the pool of one entity kind per game: the game whose memory rules fix the order of its slots, such as a free list that the game's own
 * memory writes steer, creates the entity factory and the slot policy of each game itself instead of sharing those of the definition
 * ({@link GameDefinition.Builder#setPoolLayout}). The factory and the policy may keep per-game state: the factory may give every entity a
 * reference to a system of its game, and the policy may keep the lists the pool hands it ({@link SlotPolicy#initialize}) and write their raw links
 * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.SlotList}). The layout also fixes the index base of the pool's entities ({@link #getIndexBase()})
 * and how the pool of each game grows while it runs ({@link #createGrowth}), for a game whose own lists of the kind are zero-based or grow at run
 * time.
 * <p>
 * The game calls the layout while it is created, after its systems and before any system is attached: {@link #createFactory},
 * {@link #createPolicy} and {@link #createGrowth} once each, then the pool is created, then {@link #onPoolCreated}. The calls of one game get the
 * same context, so the per-game state they share lives in a system of that game: the layout takes the system from the context
 * ({@link SystemContext#require}) and hands it what the pool's per-game state is (the policy, the growth, the allocator, the lists), through a
 * method or field of the game's own system. A system of the game reaches the pool's state that way, or later through the game
 * ({@link Game#getPool}). The kind's units stay engine entities: the unit lifecycle, its listeners, the player actions and the visual state see them
 * whatever the layout.
 * <p>
 * Determinism contract: what the layout creates depends only on the context; it draws no random value, and the only calls it makes on the systems
 * hand them objects: it reads no game state through them, since none is attached yet. A growth it creates may read the game state of a system of
 * its game when the pool grows.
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
     * Creates how the pool of one game grows while the game runs; the pool capacity of the setup or the definition is the capacity the pool starts
     * with. A growth of one game may read the state of a system of that game, such as the length of a list the game built, when the pool grows.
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
     * restores or writes the slot state as its own memory rules do (saved games, memory writes, a two-step allocation the game runs itself); the
     * owner of the kind claims the same allocator ({@link Game#claimAllocator}). By default nothing happens.
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     */
    default void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<E> allocator) {
    }
}

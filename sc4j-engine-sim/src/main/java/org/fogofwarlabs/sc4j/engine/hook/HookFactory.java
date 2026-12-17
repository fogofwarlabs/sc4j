package org.fogofwarlabs.sc4j.engine.hook;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.jetbrains.annotations.NotNull;

/**
 * Creates one hook for a new game.
 * <p>
 * Determinism contract: the created hook depends only on the setup, the map and the game's systems. The factory draws no random value and calls
 * nothing on a system; it may pass systems of {@link SystemContext#require} to the hook or return one as the hook. A hook that needs pools
 * or attached systems implements {@link GameSystem} and resolves them in its attach.
 *
 * @param <H> the hook interface
 */
@FunctionalInterface
public interface HookFactory<H> {
    /**
     * Creates the hook of a game.
     *
     * @param context the setup and the created, not yet attached systems of the game
     * @return the created hook
     */
    @NotNull H create(@NotNull SystemContext context);
}

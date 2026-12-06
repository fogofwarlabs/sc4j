package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Keeps the shared state hash of a game after each tick it ran ({@link Game#computeSharedStateHash()}), the hash every machine of the game
 * reaches, of the tick's latest run: a tick that runs again after a restore replaces its hash, so once a network session settled the log holds
 * the hashes of the final runs. A headless task adds it to the simulation
 * ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#addTickListener}) and writes the hashes ({@link TaskOutputUtils#writeTickHashes}) or
 * compares them with another machine's.
 */
public final class TickHashLog implements TickListener {
    private final @NotNull List<@NotNull Long> hashes;

    /**
     * Creates a {@link TickHashLog} instance without hashes.
     */
    public TickHashLog() {
        this.hashes = new ArrayList<>();
    }

    /**
     * @return the hash after each tick in tick order, a view that follows the log
     */
    public @NotNull List<@NotNull Long> getHashes() {
        return Collections.unmodifiableList(this.hashes);
    }

    /**
     * Called after a tick ran, for the first time or again after a restore: keeps the game's shared state hash as the tick's hash.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        long hash = game.computeSharedStateHash();

        if (tick < this.hashes.size()) {
            this.hashes.set(tick, hash);
        } else {
            this.hashes.add(hash);
        }
    }
}

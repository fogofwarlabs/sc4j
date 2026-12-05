package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Supplies what enters a tick of a {@link Simulation}: the commands of players, from a person at this machine ({@link LocalInputs}), a network
 * session, a replay or a mod's own input stream. Several inputs run in a fixed order through {@link CompositeTickInputs}. The simulation calls
 * {@link #prepare} before each run of a tick, between ticks, and {@link #submitInputs} at the tick's command point; every submitted command
 * executes at once, in submission order.
 * <p>
 * Computer players are no inputs: they act in their system's tick phase.
 * <p>
 * Determinism contract: what the inputs hand over at a tick depends only on the tick, on the game in its state before the tick and on their
 * command stream (recorded input, the turns of a network session, a replay), never on a clock of this machine. A tick that runs again (a
 * rollback, a replay seek) gets the same commands unless their owner replaced them.
 */
public interface TickInputs {
    /**
     * The inputs of a game without commands.
     */
    @NotNull TickInputs NONE = (game, tick, sink) -> {
    };

    /**
     * Called before every run of a tick, between ticks: the inputs may complete the tick's commands here, for example with predicted ones.
     *
     * @param game the game in its state before the tick
     * @param tick the tick
     * @implSpec Does nothing.
     */
    default void prepare(@NotNull Game game, int tick) {
    }

    /**
     * Hands over the commands of a tick at its command point, in their order.
     *
     * @param game the game in its state before the tick's commands
     * @param tick the tick
     * @param sink the sink of the commands, which executes them
     */
    void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink);
}

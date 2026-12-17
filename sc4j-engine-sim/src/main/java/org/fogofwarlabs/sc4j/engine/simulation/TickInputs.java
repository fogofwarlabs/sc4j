package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Supplies the commands of players for the ticks of a {@link Simulation}. The simulation calls {@link #prepare} before each run of a tick and
 * {@link #submitInputs} at the tick's command point; every submitted command executes at once, in submission order. Several inputs run in a
 * fixed order through {@link CompositeTickInputs}.
 * <p>
 * Determinism contract: the commands of a tick depend only on the tick, the simulation state before the tick and the command stream of the inputs,
 * never on a clock. A tick that runs again gets the same commands unless their owner replaced them.
 */
public interface TickInputs {
    /**
     * The inputs of a game without commands.
     */
    @NotNull TickInputs NONE = (game, tick, sink) -> {
    };

    /**
     * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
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

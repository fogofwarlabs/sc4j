package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Runs several {@link TickInputs} of one simulation in a fixed order: each tick it prepares them and asks them for their commands in list
 * order, for example a mod's own input stream after the local person's queue.
 * <p>
 * Determinism contract: the order is the list order, fixed when the inputs are created.
 */
public final class CompositeTickInputs implements TickInputs {
    private final @NotNull TickInputs @NotNull [] inputs;

    /**
     * Creates a {@link CompositeTickInputs} instance.
     *
     * @param inputs the inputs in the order they are asked; copied
     */
    public CompositeTickInputs(@NotNull List<@NotNull TickInputs> inputs) {
        this.inputs = inputs.toArray(new TickInputs[0]);
    }

    /**
     * @return the inputs in the order they are asked
     */
    public @NotNull List<@NotNull TickInputs> getInputs() {
        return List.of(this.inputs);
    }


    /**
     * Called before every run of a tick, between ticks: prepares every input in list order.
     *
     * @param game the game in its state before the tick
     * @param tick the tick
     */
    @Override
    public void prepare(@NotNull Game game, int tick) {
        for (TickInputs input : this.inputs) {
            input.prepare(game, tick);
        }
    }

    /**
     * Hands over the commands of a tick at its command point, in their order: those of every input, in list order.
     *
     * @param game the game in its state before the tick's commands
     * @param tick the tick
     * @param sink the sink of the commands, which executes them
     */
    @Override
    public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
        for (TickInputs input : this.inputs) {
            input.submitInputs(game, tick, sink);
        }
    }
}

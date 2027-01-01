package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the state of a running game between two ticks, to which the game can go back any number of times ({@link #restore}). A driver creates it
 * ({@link SimulationDriver#saveState()}).
 * <p>
 * The state contains a snapshot of the game with its state hash, the per-tick machine inputs, such as the keys that are held, and the values of the
 * parts beside the game ({@link Simulation#saveState()}).
 * <p>
 * A state is not thread-safe. It belongs to its simulation and is of no use after the game is closed.
 */
public final class SimulationState implements AutoCloseable {
    private final @NotNull Simulation simulation;

    private final int tick;
    private final byte @NotNull [] machineInputs;

    private @Nullable StateSnapshotBuffer snapshot;
    private final @NotNull List<StatePart.@NotNull SavedValues> parts;

    /**
     * Creates a {@link SimulationState} instance that holds the current state.
     *
     * @param simulation the simulation, between two ticks
     * @param parts      the parts beside the game, in the order in which they are restored
     * @throws IllegalStateException if the game cannot snapshot or a part cannot save its values
     */
    SimulationState(@NotNull Simulation simulation, @NotNull List<@NotNull StatePart> parts) {
        StateSnapshotBuffer captured = new StateSnapshotBuffer();

        captured.capture(simulation.getGame(), true);

        this.simulation = simulation;

        this.tick          = captured.getTick();
        this.machineInputs = simulation.getGame().getMachineInputs().copyValues();

        this.snapshot = captured;
        this.parts    = new ArrayList<>(parts.size());

        for (StatePart part : parts) {
            this.parts.add(part.saveValues());
        }
    }

    /**
     * @return the simulation the state belongs to
     */
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the number of ticks the game ran before the state, the tick that runs next after {@link #restore}
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return {@code true} if the state was closed and cannot be restored, {@code false} otherwise
     */
    public boolean isClosed() {
        return this.snapshot == null;
    }


    /**
     * Brings the game and the parts beside it back to the state. The ticks that ran after it are dropped, also from the recorder of the simulation;
     * their queued effects do not play, and effects that play already continue. The listeners are called as for every restore
     * ({@link TickListener#onRestore}). Must be called between two ticks.
     * <p>
     * If the call throws an {@link IllegalStateException} because a part cannot go back, the game is unchanged.
     *
     * @throws IllegalStateException if the state was closed, or a part cannot go back to it
     */
    public void restore() {
        StateSnapshotBuffer current = this.snapshot;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The state of tick {0} was closed.", this.tick);
        }

        try {
            this.simulation.restoreState(current, this.machineInputs, this.parts);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Releases the saved values. Does nothing if the state is closed.
     */
    @Override
    public void close() {
        this.snapshot = null;

        this.parts.clear();
    }
}

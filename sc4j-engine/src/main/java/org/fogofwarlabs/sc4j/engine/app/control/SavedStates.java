package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.InjectedInput;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.GameStageListener;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Keeps the saved states of the shown game by id. The ids start at {@code 1} and are not used again. The states are closed when the game is left. The
 * {@link InjectedInput} of the client is a part of the saved states.
 */
final class SavedStates implements GameStageListener {
    private final @NotNull InjectedInput input;

    private final @NotNull Map<@NotNull Integer, @NotNull SimulationState> states;
    private int lastId;

    /**
     * Creates a {@link SavedStates} instance without states.
     *
     * @param input the injected input of the client
     */
    SavedStates(@NotNull InjectedInput input) {
        this.input = input;

        this.states = new LinkedHashMap<>();
        this.lastId = 0;
    }

    /**
     * Returns a state.
     *
     * @param id the id of the state
     * @return the state
     * @throws IllegalStateException if there is no state with the id
     */
    @NotNull SimulationState get(int id) {
        SimulationState state = this.states.get(id);

        if (state == null) {
            throw this.createMissingException(id);
        }

        return state;
    }


    /**
     * Adds a state.
     *
     * @param state the state, which is closed when it is removed or the game is left
     * @return the id of the state
     */
    int add(@NotNull SimulationState state) {
        this.lastId++;
        this.states.put(this.lastId, state);

        return this.lastId;
    }

    /**
     * Removes and closes a state.
     *
     * @param id the id of the state
     * @throws IllegalStateException if there is no state with the id
     */
    void free(int id) {
        SimulationState state = this.states.remove(id);

        if (state == null) {
            throw this.createMissingException(id);
        }

        state.close();
    }

    /**
     * Called when a game was shown, before the first update of its pacer.
     *
     * @param session the session of the game
     * @param pacer   the pacer that runs the game's ticks
     */
    @Override
    public void onShown(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        this.addInput(session.getSimulation());
    }

    /**
     * Called when the shown game continues with another session, pacer or simulation: after {@link GameStage#show} of the same game
     * ({@link GameSession#isSameGame}) and after a replay restarted its simulation.
     *
     * @param session the current session of the game
     * @param pacer   the current pacer of the game's ticks
     */
    @Override
    public void onSessionChanged(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        this.addInput(session.getSimulation());
    }

    /**
     * Called after the shown game was removed from the stage ({@link GameStage#leave}). Its session is still open, and {@link GameStage#findSession}
     * returns {@code null}.
     * <p>
     * Removes and closes the states of the game.
     */
    @Override
    public void onLeft() {
        for (SimulationState state : this.states.values()) {
            state.close();
        }

        this.states.clear();
    }

    /**
     * Makes the input a part of a simulation once, also if it is one already.
     */
    private void addInput(@NotNull Simulation simulation) {
        simulation.removeStatePart(this.input);
        simulation.addStatePart(this.input);
    }

    private @NotNull IllegalStateException createMissingException(int id) {
        if (id >= 1 && id <= this.lastId) {
            return Exceptions.newIllegalStateException("The saved state {0} was freed or its game was left.", id);
        }

        return Exceptions.newIllegalStateException("There is no saved state {0}.", id);
    }
}

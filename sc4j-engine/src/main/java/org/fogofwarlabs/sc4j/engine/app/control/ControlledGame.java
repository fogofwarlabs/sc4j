package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Implements the game operations that the domain {@code Game} and the script object {@code control} share.
 */
final class ControlledGame {
    private static @NotNull String getStateName(SimulationControl.@NotNull State state) {
        return switch (state) {
            case LOADING -> "loading";
            case HELD -> "held";
            case ADVANCING, RUNNING -> "running";
            case ENDED -> "ended";
        };
    }

    private static @NotNull String getStopName(SimulationAdvance.@NotNull Stop stop) {
        return switch (stop) {
            case TICKS -> "ticks";
            case UNTIL -> "until";
            case ENDED -> "ended";
            case TIME_LIMIT -> "timeLimit";
            case ERROR -> "error";
            case BLOCKED -> "blocked";
            case CANCELLED -> "cancelled";
        };
    }


    private final @NotNull SceneClient client;
    private final @NotNull GameStage stage;
    private final @NotNull SimulationControl simulation;
    private final @NotNull GameEvents events;
    private final @NotNull SavedStates states;

    /**
     * Creates a {@link ControlledGame} instance.
     *
     * @param client     the client
     * @param stage      the stage of the client
     * @param simulation the simulation control of the client
     * @param events     the events of the games, which hold the last end
     * @param states     the saved states of the shown game
     */
    ControlledGame(@NotNull SceneClient client, @NotNull GameStage stage, @NotNull SimulationControl simulation,
                   @NotNull GameEvents events, @NotNull SavedStates states) {
        this.client     = client;
        this.stage      = stage;
        this.simulation = simulation;
        this.events     = events;
        this.states     = states;
    }

    /**
     * @return the simulation control of the client
     */
    @NotNull SimulationControl getSimulationControl() {
        return this.simulation;
    }

    /**
     * @return the number of ticks the game ran ({@link GameStage#getTick})
     */
    int getTick() {
        return this.stage.getTick();
    }


    /**
     * Computes the state hash of the shown game ({@link Game#computeStateHash()}).
     *
     * @return the hash, 16 hexadecimal digits in lower case
     * @throws IllegalStateException if no game is shown
     */
    @NotNull String computeStateHash() {
        return HexFormat.of().toHexDigits(this.requireGame().computeStateHash());
    }

    /**
     * Computes the shared state hash of the shown game ({@link Game#computeSharedStateHash()}).
     *
     * @return the hash, 16 hexadecimal digits in lower case
     * @throws IllegalStateException if no game is shown
     */
    @NotNull String computeSharedStateHash() {
        return HexFormat.of().toHexDigits(this.requireGame().computeSharedStateHash());
    }

    private @NotNull Game requireGame() {
        GameSession session = this.stage.findSession();

        if (session == null) {
            throw Exceptions.newIllegalStateException("No game is shown.");
        }

        return session.getGame();
    }

    /**
     * Describes the state of the game, the engine and the mod: {@code state}, {@code tick}, {@code kind} if a game is shown, {@code desyncCount}
     * if it is a network game, {@code end} if the game ended, {@code engineVersion}, {@code modId} and {@code modVersion}.
     *
     * @return the values by name
     */
    @NotNull Map<@NotNull String, @Nullable Object> describeState() {
        ModManifest manifest = this.client.getRun().getContext().getManifest();
        GameSession session = this.stage.findSession();
        NetworkEvents networkEvents = session != null ? session.findNetworkEvents() : null;
        SimulationEnd end = this.stage.findEnd();
        Map<String, Object> state = new LinkedHashMap<>();

        state.put("state", getStateName(this.simulation.getState()));
        state.put("tick", this.stage.getTick());

        if (session != null) {
            state.put("kind", session.getKind().name().toLowerCase(Locale.ROOT));
        }

        if (networkEvents != null) {
            state.put("desyncCount", networkEvents.getDesyncCount());
        }

        if (end != null) {
            state.put("end", GameEvents.describeEnd(end, this.stage.getTick()));
        }

        state.put("engineVersion", EngineVersion.CURRENT.toString());
        state.put("modId", manifest.getId());
        state.put("modVersion", manifest.getVersion().toString());

        return state;
    }

    /**
     * Describes the result of a stopped advance: {@code ticksRun}, {@code tick}, {@code stoppedBy} and, if the game ended, {@code end}.
     *
     * @param advance the advance
     * @param stop    the reason the advance stopped
     * @return the values by name
     */
    @NotNull Map<@NotNull String, @Nullable Object> describeAdvance(@NotNull SimulationAdvance advance, SimulationAdvance.@NotNull Stop stop) {
        Map<String, Object> end = stop == SimulationAdvance.Stop.ENDED ? this.events.describeLastEnd() : null;
        Map<String, Object> result = new LinkedHashMap<>();

        result.put("ticksRun", advance.getTicksRun());
        // Another game can be shown in the frame in which the game ended.
        result.put("tick", end != null ? end.get("tick") : this.stage.getTick());
        result.put("stoppedBy", getStopName(stop));

        if (end != null) {
            result.put("end", end);
        }

        return result;
    }

    /**
     * Creates the operation that holds the game ({@link SimulationControl#hold}). It cancels the pending operations that were added before it.
     *
     * @param reply the reply that receives the value {@code tick}
     * @return the created {@link ControlOperation} instance
     */
    @NotNull ControlOperation createHold(@NotNull ControlReply reply) {
        return new ControlAction(reply, true, () -> {
            this.simulation.hold();

            return Map.of("tick", this.stage.getTick());
        });
    }

    /**
     * Creates the operation that ends the hold of the game ({@link SimulationControl#resume}). It cancels the pending operations that were added
     * before it.
     *
     * @param reply the reply that receives an empty result
     * @return the created {@link ControlOperation} instance
     */
    @NotNull ControlOperation createResume(@NotNull ControlReply reply) {
        return new ControlAction(reply, true, () -> {
            this.simulation.resume();

            return Map.of();
        });
    }

    /**
     * Creates the operation that saves the state of the held game ({@link SimulationControl#saveState}).
     *
     * @param reply the reply that receives the values {@code id} and {@code tick}
     * @return the created {@link ControlOperation} instance
     */
    @NotNull ControlOperation createStateSave(@NotNull ControlReply reply) {
        return new ControlAction(reply, false, () -> {
            SimulationState state = this.simulation.saveState();
            Map<String, Object> result = new LinkedHashMap<>();

            result.put("id", this.states.add(state));
            result.put("tick", state.getTick());

            return result;
        });
    }

    /**
     * Creates the operation that brings the held game back to a saved state ({@link SimulationControl#restoreState}).
     *
     * @param reply the reply that receives the value {@code tick}
     * @param id    the id of the state
     * @return the created {@link ControlOperation} instance
     */
    @NotNull ControlOperation createStateLoad(@NotNull ControlReply reply, int id) {
        return new ControlAction(reply, false, () -> {
            this.simulation.restoreState(this.states.get(id));

            return Map.of("tick", this.stage.getTick());
        });
    }

    /**
     * Creates the operation that frees a saved state.
     *
     * @param reply the reply that receives an empty result
     * @param id    the id of the state
     * @return the created {@link ControlOperation} instance
     */
    @NotNull ControlOperation createStateFree(@NotNull ControlReply reply, int id) {
        return ControlAction.of(reply, () -> this.states.free(id));
    }

    /**
     * Creates the operation that ends the client after the frame ({@link SceneClient#requestQuit()}).
     *
     * @param reply the reply that receives an empty result
     * @return the created {@link ControlOperation} instance
     */
    @NotNull ControlOperation createQuit(@NotNull ControlReply reply) {
        return ControlAction.of(reply, this.client::requestQuit);
    }
}

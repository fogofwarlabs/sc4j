package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleCondition;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorParameterException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Handles the domain {@code Game}, which returns the state and the state hashes of a client's games, holds, advances and resumes them and goes back
 * to saved states ({@link ControlledGame}). {@link #sendEvents()} sends the event {@code Game.ended} once for each game that ends,
 * {@code Game.desynced} for each desync of a network game and {@code Game.departed} once for each other participant that departed. The event
 * {@code Game.stopIgnored} is sent once for a tick that did not end after its time limit ({@link #sendStopIgnored}).
 */
final class GameDomain implements ScriptInspectorDomain {
    private static final @NotNull String NAME = "Game";
    private static final @NotNull String STOP_IGNORED_EVENT = "stopIgnored";

    private static final @NotNull String TIME_LIMIT_PARAMETER = "timeLimit";
    private static final @NotNull String TICK_TIME_LIMIT_PARAMETER = "tickTimeLimit";

    /**
     * Reads a time limit in milliseconds. A parameter that is absent or {@code null} gives {@link SimulationAdvance#NO_TIME_LIMIT}.
     */
    private static double readTimeLimit(@NotNull ScriptInspectorRequest request, @NotNull String name) {
        if (request.getParameters().get(name) == null) {
            return SimulationAdvance.NO_TIME_LIMIT;
        }

        double timeLimit = request.getDouble(name, 0);

        if (!(timeLimit > 0)) {
            throw new ScriptInspectorParameterException(name, "a number of milliseconds above 0");
        }

        return timeLimit;
    }

    private static int readStateId(@NotNull ScriptInspectorRequest request) {
        int id = request.getInt("id", 0);

        if (id < 1) {
            throw new ScriptInspectorParameterException("id", "the id of a saved state, a whole number of 1 or more");
        }

        return id;
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull ControlConsole console;

    private final @NotNull ControlOperations operations;
    private final @NotNull ControlledGame game;
    private final @NotNull GameEvents events;

    /**
     * Creates a {@link GameDomain} instance.
     *
     * @param inspector  the inspector of the requests
     * @param console    the console that evaluates the conditions of advances and whose script code receives the events
     * @param operations the operations of the client
     * @param game       the game operations
     * @param events     the events of the games, which hold those that are not sent
     */
    GameDomain(@NotNull ScriptInspector inspector, @NotNull ControlConsole console,
               @NotNull ControlOperations operations, @NotNull ControlledGame game, @NotNull GameEvents events) {
        this.inspector = inspector;
        this.console   = console;

        this.operations = operations;
        this.game       = game;
        this.events     = events;
    }

    /**
     * @return the name of the domain, the text before the dot of its methods and events
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Handles a request on the thread that calls {@link ScriptInspector#runRequests()}, never within a pause of the debugger. The requests of
     * a connection are handled in the order in which they were sent. The request may be answered later and from any thread.
     * A {@link RuntimeException} other than {@link ScriptInspectorParameterException} is logged and answered with an error that has its message.
     *
     * @param request the request
     * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
     */
    @Override
    public void handleRequest(@NotNull ScriptInspectorRequest request) {
        ControlReply reply = new RequestReply(this.inspector, request);

        switch (request.getMethod()) {
            case "getState" -> this.operations.start(new ControlAction(reply, false, this.game::describeState));
            case "getStateHash" -> this.operations.start(new ControlAction(reply, false, this::describeStateHashes));
            case "advance" -> this.advance(request, reply);
            case "hold" -> this.operations.start(this.game.createHold(reply));
            case "resume" -> this.operations.start(this.game.createResume(reply));
            case "saveState" -> this.operations.start(this.game.createStateSave(reply));
            case "loadState" -> this.operations.start(this.game.createStateLoad(reply, readStateId(request)));
            case "freeState" -> this.operations.start(this.game.createStateFree(reply, readStateId(request)));
            case "quit" -> this.operations.start(this.game.createQuit(reply));
            default -> request.failUnknownMethod();
        }
    }

    /**
     * Sends the ends, desyncs and departures that were reported since the last call, in the order of their reports: to the connections that have
     * the domain enabled, as an event of the domain, and to the script code, as the event with the same name and values.
     */
    void sendEvents() {
        for (GameEvents.PendingEvent event : this.events.removePendingEvents()) {
            Map<String, Object> values = event.describe();

            this.inspector.sendEvent(this, event.getName(), values);
            this.console.sendEvent(event.getName(), values);
        }
    }

    /**
     * Sends the event {@code Game.stopIgnored} to the connections that have the domain enabled. The script code does not receive it. Can be called on
     * any thread.
     *
     * @param tick   the tick that did not end after its time limit
     * @param millis the time that the tick has run in milliseconds
     */
    void sendStopIgnored(int tick, long millis) {
        this.inspector.sendEvent(this, STOP_IGNORED_EVENT, Map.of("tick", tick, "millis", millis));
    }

    private @NotNull Map<@NotNull String, @Nullable Object> describeStateHashes() {
        Map<String, Object> described = new LinkedHashMap<>();

        described.put("tick", this.game.getTick());
        described.put("stateHash", this.game.computeStateHash());
        described.put("sharedStateHash", this.game.computeSharedStateHash());

        return described;
    }

    private void advance(@NotNull ScriptInspectorRequest request, @NotNull ControlReply reply) {
        int ticks = request.getInt("ticks", 0);
        String until = request.findText("until");
        double timeLimit = readTimeLimit(request, TIME_LIMIT_PARAMETER);
        double tickTimeLimit = request.getParameters().containsKey(TICK_TIME_LIMIT_PARAMETER) ? readTimeLimit(request, TICK_TIME_LIMIT_PARAMETER)
                                                                                              : SimulationAdvance.DEFAULT_TICK_TIME_LIMIT;
        ScriptConsoleCondition condition = null;

        if (ticks < 1) {
            throw new ScriptInspectorParameterException("ticks", "a whole number of 1 or more");
        }

        if (until != null) {
            try {
                condition = this.console.createCondition(until);
            } catch (ScriptException exception) {
                request.fail(String.valueOf(exception.getMessage()));

                return;
            }
        }

        this.operations.start(new ControlAdvance(this.game, reply, ticks, condition, timeLimit, tickTimeLimit));
    }
}

package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Represents the control of a client by an external program. The program connects to a {@link ScriptInspector} and controls the games, the input
 * and the pictures of the client with the domains {@code Game}, {@code Page} and {@code Input} or with script code and its object
 * {@code control}. A client has a control if its launch request has a control port ({@link SceneClient#findControl()}).
 * <p>
 * Each game that the client shows on its {@link GameStage} ({@link SceneClient#getStage()}) is held before its first tick and advances on request
 * ({@link #getSimulationControl()}).
 * <p>
 * A mod can add script functions while its factory creates the first scene ({@link #addConsoleApi}) and domains at any time
 * ({@link #addDomain}). If the script runtime is not available, for example on a platform without its native library, the domains are available
 * and script code is not.
 * <p>
 * All methods must be called on the client thread. Requests and script code run at the start of a frame, before the scenes update. An operation
 * that runs over several frames is answered at the end of the frame that shows its result.
 */
public final class ClientControl {
    private final @NotNull SimulationControl simulation;
    private final @NotNull ScriptInspector inspector;
    private final @NotNull ControlConsole console;

    /**
     * Creates a {@link ClientControl} instance.
     *
     * @param simulation the simulation control of the client
     * @param inspector  the inspector that receives the requests
     * @param console    the console of the script code
     */
    ClientControl(@NotNull SimulationControl simulation, @NotNull ScriptInspector inspector, @NotNull ControlConsole console) {
        this.simulation = simulation;
        this.inspector  = inspector;
        this.console    = console;
    }

    /**
     * @return the control of the client time and of the ticks of the shown game, whose frame methods the client calls
     */
    public @NotNull SimulationControl getSimulationControl() {
        return this.simulation;
    }

    /**
     * Returns the address of the WebSocket on which the control accepts connections.
     *
     * @return the {@code ws://} address
     * @throws IllegalStateException if the client did not start or is closed
     */
    public @NotNull String getSocketUrl() {
        String socketUrl = this.inspector.findSocketUrl();

        if (socketUrl == null) {
            throw Exceptions.newIllegalStateException("The control port is closed.");
        }

        return socketUrl;
    }


    /**
     * Adds namespaces and preludes to the script console, after those of the object {@code control}. Must be called while the mod's factory
     * creates the first scene, before the console opens.
     *
     * @param api the namespaces and preludes
     * @throws IllegalStateException if the console was opened already
     */
    public void addConsoleApi(@NotNull ScriptConsoleApi api) {
        this.console.addApi(api);
    }

    /**
     * Adds a domain. Its methods run on the client thread at the start of a frame.
     *
     * @param domain the domain
     * @throws IllegalArgumentException if a domain with the same name exists
     */
    public void addDomain(@NotNull ScriptInspectorDomain domain) {
        this.inspector.addDomain(domain);
    }

    /**
     * Sends an event of an added domain to the connections that have the domain enabled.
     *
     * @param domain     the domain
     * @param event      the name of the event without the domain
     * @param parameters the parameters of the event, JSON values
     * @throws IllegalArgumentException if the domain was not added or a parameter is not a JSON value
     */
    public void sendEvent(@NotNull ScriptInspectorDomain domain, @NotNull String event, @NotNull Map<@NotNull String, @Nullable Object> parameters) {
        this.inspector.sendEvent(domain, event, parameters);
    }

    /**
     * Calls the listeners that script code added for an event with {@code control.on}. Does nothing if no script console is open.
     *
     * @param event  the name of the event
     * @param values the arguments of the listeners, plain values of {@link ScriptMachine}
     * @throws IllegalArgumentException if a value is no plain value
     * @throws IllegalStateException    if a function of the script code runs
     */
    public void sendScriptEvent(@NotNull String event, @Nullable Object @NotNull ... values) {
        this.console.sendEvent(event, values);
    }
}

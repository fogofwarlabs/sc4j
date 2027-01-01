package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsole;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleCondition;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the script console of a client control and the APIs that it is opened with. If the script runtime is not available, no console opens.
 */
final class ControlConsole {
    private static final @NotNull Logger LOGGER = Logger.of(ControlConsole.class);

    private static final @NotNull String CONSOLE_NAME = "Client";

    private final @NotNull ScriptInspector inspector;
    private final @NotNull WorkScope work;

    private final @NotNull List<@NotNull ScriptConsoleApi> apis;
    private @Nullable ScriptConsole console;
    private boolean opened;

    /**
     * Creates a {@link ControlConsole} instance without APIs that is not open.
     *
     * @param inspector the inspector whose connections run the script code
     * @param work      the work scope of the script runtime
     */
    ControlConsole(@NotNull ScriptInspector inspector, @NotNull WorkScope work) {
        this.inspector = inspector;
        this.work      = work;

        this.apis    = new ArrayList<>();
        this.console = null;
        this.opened  = false;
    }


    /**
     * Adds an API after the others.
     *
     * @param api the namespaces and preludes
     * @throws IllegalStateException if {@link #open} was called
     */
    void addApi(@NotNull ScriptConsoleApi api) {
        if (this.opened) {
            throw Exceptions.newIllegalStateException("Script functions can only be added before the script console opens.");
        }

        this.apis.add(api);
    }

    /**
     * Opens the script console with the added APIs. If the script runtime is not available, a warning is logged and no console opens.
     *
     * @throws ModException if a prelude fails
     */
    void open() throws ModException {
        this.opened = true;

        try {
            this.console = ScriptConsole.open(CONSOLE_NAME, this.work, this.inspector, this.apis);
        } catch (IOException exception) {
            LOGGER.warning("CONTROL: script console not available: {0}", exception.getMessage());
        } catch (ScriptException exception) {
            throw ModException.create(exception, "The script functions of the client control failed: {0}", exception.getMessage());
        }
    }

    /**
     * Creates a condition of an expression ({@link ScriptConsole#createCondition}).
     *
     * @param expression the expression
     * @return the created {@link ScriptConsoleCondition} instance
     * @throws ScriptException if no console is open, the expression does not compile or the memory runs out
     */
    @NotNull ScriptConsoleCondition createCondition(@NotNull String expression) throws ScriptException {
        ScriptConsole current = this.console;

        if (current == null) {
            throw ScriptException.newError("No script machine is attached.");
        }

        return current.createCondition(expression);
    }

    /**
     * Calls the listeners that script code added for an event. Does nothing if no console is open.
     *
     * @param event  the name of the event
     * @param values the arguments of the listeners, plain values of {@link ScriptMachine}
     * @throws IllegalArgumentException if a value is no plain value
     * @throws IllegalStateException    if a function of the script code runs
     */
    void sendEvent(@NotNull String event, @Nullable Object @NotNull ... values) {
        ScriptConsole current = this.console;

        if (current != null) {
            current.sendEvent(event, values);
        }
    }

    /**
     * Closes the console if one is open.
     */
    void close() {
        ScriptConsole current = this.console;

        this.console = null;

        if (current != null) {
            current.close();
        }
    }
}

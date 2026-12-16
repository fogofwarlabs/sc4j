package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/**
 * Gives Chrome and Edge DevTools a console and a debugger on a script machine: a server on {@code 127.0.0.1} that speaks the {@code Runtime}
 * and {@code Debugger} domains of the Chrome DevTools Protocol ({@link InspectorServer}, {@link InspectorSession}).
 * <p>
 * The host starts the server ({@link #start}) and attaches the target it exposes ({@link #attach}): a debuggable machine with its script
 * files and execution contexts ({@link ScriptInspectorTarget}). The inspector serves one target at a time; attaching another one leaves the
 * previous one. Console code of DevTools waits in a queue until the host calls {@link #runRequests} on its thread between the calls of the
 * machine, or until a pause of the debugger ({@link InspectorDebugger}); it runs there and its answer goes back on the session's thread. The
 * host sends the log messages and uncaught errors of the target with {@link #sendConsoleMessage} and {@link #sendException}.
 * <p>
 * The host's thread calls {@link #attach}, {@link #detach}, {@link #runRequests} and the send methods; any thread calls {@link #start} and
 * {@link #stop}. The server's accept loop, connections and session writers run on the blocking lane of a child scope of the inspector's work
 * scope, which {@link #stop} closes.
 */
public final class ScriptInspector {
    /**
     * The address the server listens on.
     */
    public static final @NotNull String HOST = "127.0.0.1";

    /**
     * The time a request waits for the host or a pause before it is answered with an error, while the host runs no requests.
     */
    static final long TASK_TIMEOUT_NANOSECONDS = 5_000_000_000L;
    /**
     * The address of the DevTools frontend for Node.js, without the server's address, which follows it.
     */
    static final @NotNull String FRONTEND_URL = "devtools://devtools/bundled/js_app.html?experiments=true&v8only=true&ws=";

    private static final @NotNull Logger LOGGER = Logger.of(ScriptInspector.class);

    private static final @NotNull String ERROR_CLASS = "Error";
    private static final @NotNull Pattern ERROR_NAME = Pattern.compile("[A-Za-z_$][\\w$]*");

    private static @NotNull String findLogType(@NotNull LogLevel level) {
        return switch (level) {
            case ERROR -> "error";
            case WARNING -> "warning";
            case DEBUG, TRACE -> "debug";
            default -> "log";
        };
    }


    private final @NotNull String name;
    private final @NotNull WorkScope work;
    private final @NotNull Object lock;

    private final @NotNull List<InspectorSession> sessions;
    private final @NotNull Queue<InspectorTask> tasks;

    /**
     * The objects of the console messages and exceptions, which give no object an id.
     */
    private final @NotNull InspectorObjects logObjects;
    private final @NotNull InspectorDebugger debugger;

    private volatile @Nullable InspectorServer server;
    private volatile @Nullable InspectedTarget inspected;

    private int nextContextId;

    /**
     * Creates a {@link ScriptInspector} instance whose server does not run.
     *
     * @param name the name of the inspector, which DevTools shows for the server
     * @param work the work scope the server's scope opens in, such as the script runtime's
     */
    public ScriptInspector(@NotNull String name, @NotNull WorkScope work) {
        this.name = name;
        this.work = work;
        this.lock = new Object();

        this.sessions = new CopyOnWriteArrayList<>();
        this.tasks    = new ConcurrentLinkedQueue<>();

        this.logObjects = new InspectorObjects();
        this.debugger   = new InspectorDebugger(this);

        this.server    = null;
        this.inspected = null;

        this.nextContextId = 1;
    }

    /**
     * @return the name of the inspector, which DevTools shows for the server
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the server runs, {@code false} otherwise
     */
    public boolean isRunning() {
        return this.server != null;
    }

    /**
     * @return the port the server listens on, or {@code -1} if it does not run
     */
    public int getPort() {
        InspectorServer current = this.server;

        return current == null ? -1 : current.getPort();
    }

    /**
     * @return the address of the DevTools frontend on the server, or {@code null} if it does not run
     */
    public @Nullable String getFrontendUrl() {
        InspectorServer current = this.server;

        return current == null ? null : FRONTEND_URL + HOST + ":" + current.getPort() + "/" + current.getTargetId();
    }

    /**
     * Finds the attached target.
     *
     * @return the target, or {@code null} if the inspector is attached to none
     */
    public @Nullable ScriptInspectorTarget findTarget() {
        InspectedTarget current = this.inspected;

        return current == null ? null : current.getTarget();
    }

    /**
     * Finds the attached target with its execution contexts and script files.
     *
     * @return the target, or {@code null} if the inspector is attached to none
     */
    @Nullable InspectedTarget findInspected() {
        return this.inspected;
    }

    /**
     * @return the debugger of the attached target
     */
    @NotNull InspectorDebugger getDebugger() {
        return this.debugger;
    }

    /**
     * @return the sessions of the server
     */
    @NotNull List<InspectorSession> getSessions() {
        return this.sessions;
    }

    /**
     * @return {@code true} if a session receives the {@code Debugger} events, {@code false} otherwise
     */
    boolean hasDebuggerSessions() {
        for (InspectorSession session : this.sessions) {
            if (session.isDebuggerEnabled()) {
                return true;
            }
        }

        return false;
    }


    /**
     * Starts the server on a port of {@value #HOST}, after stopping a server that runs on another port.
     *
     * @param port the port, or {@code 0} for a free one
     * @return the port the server listens on
     * @throws IOException           if the server cannot listen on the port
     * @throws IllegalStateException if the inspector's work scope is closed
     */
    public int start(int port) throws IOException {
        synchronized (this.lock) {
            InspectorServer current = this.server;

            if (current != null && (port == 0 || current.getPort() == port)) {
                return current.getPort();
            }
        }

        this.stop();

        synchronized (this.lock) {
            InspectorServer current = this.server;

            if (current != null) {
                return current.getPort();
            }

            InspectorServer started = InspectorServer.start(this, port, UUID.randomUUID().toString(), this.work);

            this.server = started;

            LOGGER.info("DEVTOOLS CONSOLE: {0}", this.getFrontendUrl());

            return started.getPort();
        }
    }

    /**
     * Stops the server: stops listening, closes its sessions, leaves the attached target, whose pause resumes, then closes the server's work
     * scope.
     */
    public void stop() {
        InspectorServer stopped;

        synchronized (this.lock) {
            stopped = this.server;

            if (stopped == null) {
                return;
            }

            this.server    = null;
            this.inspected = null;

            stopped.stopListening();

            for (InspectorSession session : this.sessions) {
                session.close();
            }

            this.sessions.clear();
            this.tasks.clear();
        }

        this.debugger.detach();
        stopped.close();
    }

    /**
     * Attaches the inspector to a target while the server runs: leaves the previous target, creates the execution contexts, attaches the
     * debugger and tells the sessions that the contexts and scripts changed. The target's machine must be debuggable.
     *
     * @param target the target
     * @return {@code true} if the inspector attached to the target, {@code false} if the server does not run
     * @throws IllegalArgumentException if the target has no execution context
     */
    public boolean attach(@NotNull ScriptInspectorTarget target) {
        synchronized (this.lock) {
            InspectorServer current = this.server;

            if (current == null) {
                return false;
            }

            InspectedTarget attached = new InspectedTarget(target, this.nextContextId, current.getTargetId());

            this.nextContextId += attached.getContexts().size();
            this.inspected = attached;

            this.debugger.attach(attached);

            for (InspectorSession session : this.sessions) {
                session.onTargetAttached(attached);
            }

            LOGGER.info("DEVTOOLS CONSOLE: {0}: {1}", target.getName(), this.getFrontendUrl());

            return true;
        }
    }

    /**
     * Detaches the inspector from a target when it is attached to it: the sessions forget its contexts and objects, and its pause resumes.
     *
     * @param target the target
     */
    public void detach(@NotNull ScriptInspectorTarget target) {
        synchronized (this.lock) {
            InspectedTarget current = this.inspected;

            if (current == null || current.getTarget() != target) {
                return;
            }

            this.inspected = null;

            for (InspectorSession session : this.sessions) {
                session.onTargetDetached();
            }
        }

        this.debugger.detach();
    }

    /**
     * Runs the requests that wait, on the host's thread between the calls of the attached target's machine; does nothing while no target is
     * attached.
     */
    public void runRequests() {
        InspectedTarget current = this.inspected;

        if (current != null) {
            this.runTasks(current);
        }
    }

    /**
     * Runs the requests that wait, on the host's thread or within a pause of the debugger.
     *
     * @param target the attached target
     */
    void runTasks(@NotNull InspectedTarget target) {
        for (InspectorTask task = this.tasks.poll(); task != null; task = this.tasks.poll()) {
            if (task.claim()) {
                task.getSession().runTask(task, target);
            }
        }
    }

    /**
     * Adds a request that runs when the host runs the requests, or at once within the pause when the debugger pauses the machine.
     *
     * @param task the request
     */
    void queue(@NotNull InspectorTask task) {
        this.tasks.add(task);

        InspectedTarget current = this.inspected;

        if (current != null && current.getDebugger().isPaused()) {
            try {
                current.getDebugger().runInPause(() -> this.runTasks(current));
            } catch (IllegalStateException exception) {
                // The machine closed during the pause; the request times out.
            }
        }
    }

    /**
     * Adds a session of the server.
     *
     * @param session the session
     */
    void addSession(@NotNull InspectorSession session) {
        this.sessions.add(session);
    }

    /**
     * Removes a closed session with its breakpoints; a pause resumes when no session debugs any more.
     *
     * @param session the session
     */
    void removeSession(@NotNull InspectorSession session) {
        this.sessions.remove(session);
        this.debugger.removeBreakpoints(session);
        this.debugger.updateEnabled();
    }

    /**
     * Enables the {@code Runtime} events of a session and sends it the execution contexts of the attached target as one step under the lock of
     * the inspector.
     *
     * @param session the session
     */
    void enableRuntime(@NotNull InspectorSession session) {
        synchronized (this.lock) {
            session.setRuntimeEnabled(true);

            InspectedTarget current = this.inspected;

            if (current != null) {
                session.sendContexts(current);
            }
        }
    }

    /**
     * Enables the {@code Debugger} events of a session and sends it the scripts of the attached target as one step under the lock of the
     * inspector; the debugger of the target pauses from then on.
     *
     * @param session the session
     */
    void enableDebugger(@NotNull InspectorSession session) {
        synchronized (this.lock) {
            session.setDebuggerEnabled(true);

            InspectedTarget current = this.inspected;

            if (current != null) {
                session.sendScripts(current);
            }
        }

        this.debugger.updateEnabled();
    }

    /**
     * Sends a console message of a target to the sessions, in its default execution context, while the inspector is attached to the target.
     *
     * @param target the target that the message comes from
     * @param level  the level of the message
     * @param text   the text of the message
     */
    public void sendConsoleMessage(@NotNull ScriptInspectorTarget target, @NotNull LogLevel level, @NotNull String text) {
        InspectedTarget current = this.inspected;

        if (current == null || current.getTarget() != target) {
            return;
        }

        Map<String, Object> argument = new LinkedHashMap<>();
        Map<String, Object> parameters = new LinkedHashMap<>();

        argument.put("type", "string");
        argument.put("value", text);

        parameters.put("type", findLogType(level));
        parameters.put("args", List.of(argument));
        parameters.put("executionContextId", current.getDefaultContext().getId());
        parameters.put("timestamp", (double) System.currentTimeMillis());

        this.sendEvent("Runtime.consoleAPICalled", parameters);
    }

    /**
     * Sends an uncaught script error of a target to the sessions as an exception, in its default execution context, while the inspector is
     * attached to the target; frames in the host's files are left out.
     *
     * @param target    the target that the error comes from
     * @param errorText the error as text: its name and message
     * @param stack     the script stack of the error, or {@code null} if it has none
     */
    public void sendException(@NotNull ScriptInspectorTarget target, @NotNull String errorText, @Nullable String stack) {
        InspectedTarget current = this.inspected;

        if (current == null || current.getTarget() != target) {
            return;
        }

        int nameEnd = errorText.indexOf(':');
        String className = nameEnd > 0 && ERROR_NAME.matcher(errorText.substring(0, nameEnd)).matches() ? errorText.substring(0, nameEnd)
                                                                                                        : ERROR_CLASS;
        String description = stack == null ? errorText : errorText + "\n" + stack;
        Map<String, Object> details = this.logObjects.createErrorDetails(current, className, description);
        Map<String, Object> parameters = new LinkedHashMap<>();

        details.put("executionContextId", current.getDefaultContext().getId());

        parameters.put("timestamp", (double) System.currentTimeMillis());
        parameters.put("exceptionDetails", details);

        this.sendEvent("Runtime.exceptionThrown", parameters);
    }

    private void sendEvent(@NotNull String method, @NotNull Map<String, Object> parameters) {
        Map<String, Object> event = new LinkedHashMap<>();

        event.put("method", method);
        event.put("params", parameters);

        String text = JsonWriterUtils.write(event);

        for (InspectorSession session : this.sessions) {
            if (session.isRuntimeEnabled()) {
                session.sendText(text);
            }
        }
    }
}

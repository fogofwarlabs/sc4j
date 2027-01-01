package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/**
 * Provides Chrome and Edge DevTools with a console and a debugger for a script machine: a server on {@code 127.0.0.1} that implements methods
 * of the {@code Runtime} and {@code Debugger} domains of the Chrome DevTools Protocol ({@link InspectorServer}, {@link InspectorSession}).
 * Any other method, except those of the added domains, is answered with an error.
 * <p>
 * A client that connects to the port can run code in the machine and call the added domains. A mod must start the server ({@link #start}) only
 * on request of the user.
 * <p>
 * The host attaches the target it exposes ({@link #attach}): a debuggable machine with its script files and execution contexts
 * ({@link ScriptInspectorTarget}). The inspector serves one target at a time; attaching another one detaches the previous one. Console code of
 * DevTools is queued until the host calls {@link #runRequests} on its thread between the calls of the machine, or until a pause of the debugger
 * ({@link InspectorDebugger}), and runs there. The host sends the log messages and uncaught errors of the target with
 * {@link #sendConsoleMessage} and {@link #sendException}. For each connection at most {@value InspectorOutput#LOG_LINE_LIMIT} console messages
 * are queued; further ones replace the oldest, and one message with their number is sent instead. A connection is closed if
 * {@value InspectorOutput#MESSAGE_LIMIT} other messages are queued.
 * <p>
 * The host may add domains to the protocol ({@link #addDomain}). {@link #runRequests} runs their requests and the console code in the order of
 * arrival. Requests of added domains also run while no target is attached, but not within a pause of the debugger.
 * <p>
 * The host's thread calls {@link #attach}, {@link #detach}, {@link #runRequests}, {@link #failAwaited}, {@link #sendConsoleMessage} and
 * {@link #sendException}; any thread calls the other methods. The server's accept loop and connections run on the blocking lane of a
 * child scope of the inspector's work scope and the session writers on threads of that scope, which {@link #stop} closes.
 */
@OpenToMods("The server accepts connections only from this computer. Script code runs only in the script machine; a domain has only its owner's methods.")
public final class ScriptInspector {
    private static final @NotNull Logger LOGGER = Logger.of(ScriptInspector.class);

    /**
     * The address the server listens on.
     */
    public static final @NotNull String HOST = "127.0.0.1";

    /**
     * The address of the DevTools frontend for Node.js up to the address of the server's target.
     */
    static final @NotNull String FRONTEND_URL = "devtools://devtools/bundled/js_app.html?experiments=true&v8only=true&ws=";

    private static final @NotNull Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(5);
    private static final long STOP_TIMEOUT_NANOS = 1_000_000_000L;

    private static final @NotNull Set<@NotNull String> OWN_DOMAINS = Set.of("Runtime", "Debugger");

    private static final @NotNull String DETACHED_MESSAGE = "The script machine was detached.";

    private static final @NotNull String WARNING_TYPE = "warning";
    private static final @NotNull String ERROR_CLASS = "Error";
    private static final @NotNull Pattern ERROR_NAME = Pattern.compile("[A-Za-z_$][\\w$]*");

    /**
     * Represents a queued request of an added domain.
     */
    private static final class DomainTask implements InspectorTask {
        private final @NotNull ScriptInspectorDomain domain;
        private final @NotNull ScriptInspectorRequest request;

        private DomainTask(@NotNull ScriptInspectorDomain domain, @NotNull ScriptInspectorRequest request) {
            this.domain  = domain;
            this.request = request;
        }

        /**
         * @return {@code true} if the task runs in the script machine, {@code false} otherwise
         */
        @Override
        public boolean isScriptTask() {
            return false;
        }

        /**
         * Runs the task.
         *
         * @param target the attached target, or {@code null} if a task of an added domain runs while none is attached
         */
        @Override
        public void run(@Nullable InspectedTarget target) {
            try {
                this.domain.handleRequest(this.request);
            } catch (ScriptInspectorParameterException exception) {
                this.request.fail(exception);
            } catch (RuntimeException exception) {
                LOGGER.exception(LogLevel.ERROR, exception, "INSPECTOR: the request {0} failed", this.request.getQualifiedMethod());

                this.request.fail(exception);
            }
        }
    }

    /**
     * Represents the release of the script objects of a closed session.
     */
    private static final class ReleaseTask implements InspectorTask {
        private final @NotNull InspectorSession session;

        private ReleaseTask(@NotNull InspectorSession session) {
            this.session = session;
        }

        /**
         * @return {@code true} if the task runs in the script machine, {@code false} otherwise
         */
        @Override
        public boolean isScriptTask() {
            return true;
        }

        /**
         * Runs the task.
         *
         * @param target the attached target, or {@code null} if a task of an added domain runs while none is attached
         */
        @Override
        public void run(@Nullable InspectedTarget target) {
            if (target != null) {
                this.session.releaseObjects(target);
            }
        }
    }


    /**
     * Creates an event of the Chrome DevTools Protocol.
     *
     * @param method     the method of the event with its domain
     * @param parameters the parameters
     * @return the event, as JSON
     */
    static @NotNull String createEvent(@NotNull String method, @NotNull Map<String, Object> parameters) {
        Map<String, Object> event = new LinkedHashMap<>();

        event.put("method", method);
        event.put("params", parameters);

        return JsonWriterUtils.write(event);
    }

    private static @NotNull String findLogType(@NotNull LogLevel level) {
        return switch (level) {
            case ERROR -> "error";
            case WARNING -> WARNING_TYPE;
            case DEBUG, TRACE -> "debug";
            default -> "log";
        };
    }

    /**
     * Creates the event of a console message.
     */
    private static @NotNull String createLogLine(int contextId, @NotNull String type, @NotNull String text) {
        Map<String, Object> argument = new LinkedHashMap<>();
        Map<String, Object> parameters = new LinkedHashMap<>();

        argument.put("type", "string");
        argument.put("value", text);

        parameters.put("type", type);
        parameters.put("args", List.of(argument));
        parameters.put("executionContextId", contextId);
        parameters.put("timestamp", (double) System.currentTimeMillis());

        return createEvent("Runtime.consoleAPICalled", parameters);
    }


    private final @NotNull String name;
    private final @NotNull WorkScope work;
    private final @NotNull Object lock;

    private final @NotNull List<@NotNull InspectorSession> sessions;
    private final @NotNull Queue<@NotNull InspectorTask> tasks;
    private final @NotNull InspectorPromises promises;
    private final @NotNull ConcurrentMap<@NotNull String, @NotNull ScriptInspectorDomain> domains;

    private volatile long requestTimeoutNanos;

    /**
     * The remote objects of the console messages and exceptions, which have no ids.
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
     * @param work the parent of the work scope of the server
     */
    public ScriptInspector(@NotNull String name, @NotNull WorkScope work) {
        this.name = name;
        this.work = work;
        this.lock = new Object();

        this.sessions = new CopyOnWriteArrayList<>();
        this.tasks    = new ConcurrentLinkedQueue<>();
        this.promises = new InspectorPromises(this);
        this.domains  = new ConcurrentHashMap<>();

        this.requestTimeoutNanos = DEFAULT_REQUEST_TIMEOUT.toNanos();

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
     * @return {@code true} if a client is connected to the server, {@code false} otherwise
     */
    public boolean isConnected() {
        return !this.sessions.isEmpty();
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
    public @Nullable String findFrontendUrl() {
        InspectorServer current = this.server;

        return current == null ? null : FRONTEND_URL + current.getTargetAddress();
    }

    /**
     * @return the WebSocket address ({@code ws://}) of the server's target, which changes with each start, or {@code null} if the server does not run
     */
    public @Nullable String findSocketUrl() {
        InspectorServer current = this.server;

        return current == null ? null : current.getSocketUrl();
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
     * @return the requests whose promise is pending
     */
    @NotNull InspectorPromises getPromises() {
        return this.promises;
    }

    /**
     * Finds an added domain.
     *
     * @param domainName the name of the domain
     * @return the domain, or {@code null} if no added domain has the name
     */
    @Nullable ScriptInspectorDomain findDomain(@NotNull String domainName) {
        return this.domains.get(domainName);
    }

    /**
     * @return the longest time in nanoseconds that a request to the script machine is queued
     */
    long getRequestTimeoutNanos() {
        return this.requestTimeoutNanos;
    }

    /**
     * Sets how long a request to the script machine is queued before it is answered with an error. The default is five seconds. The limit does
     * not apply to requests of added domains.
     *
     * @param requestTimeout the longest time, or {@code null} for no limit
     */
    public void setRequestTimeout(@Nullable Duration requestTimeout) {
        this.requestTimeoutNanos = requestTimeout == null ? Long.MAX_VALUE : requestTimeout.toNanos();
    }

    /**
     * @return the sessions of the server
     */
    @NotNull List<@NotNull InspectorSession> getSessions() {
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
     * Adds a domain to every connection.
     *
     * @param domain the domain
     * @throws IllegalArgumentException if the name of the domain is {@code Runtime}, {@code Debugger} or that of an added domain
     */
    public void addDomain(@NotNull ScriptInspectorDomain domain) {
        String domainName = domain.getName();

        if (OWN_DOMAINS.contains(domainName) || this.domains.putIfAbsent(domainName, domain) != null) {
            throw Exceptions.newIllegalArgumentException("The inspector already has a domain {0}.", domainName);
        }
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

            LOGGER.info("DEVTOOLS CONSOLE: {0}", this.findFrontendUrl());

            return started.getPort();
        }
    }

    /**
     * Stops the server: stops listening, detaches the target and resumes its pause, and answers the open requests with an error. Sends the
     * queued messages for at most one second, closes the connections and closes the server's work scope.
     */
    public void stop() {
        InspectorServer stopped;
        List<InspectorSession> open;

        synchronized (this.lock) {
            stopped = this.server;

            if (stopped == null) {
                return;
            }

            this.server    = null;
            this.inspected = null;

            stopped.stopListening();

            open = List.copyOf(this.sessions);

            this.sessions.clear();
            this.tasks.clear();
        }

        this.debugger.detach();

        for (InspectorSession session : open) {
            session.finish();
        }

        this.promises.failAll(DETACHED_MESSAGE);

        long deadline = System.nanoTime() + STOP_TIMEOUT_NANOS;

        for (InspectorSession session : open) {
            session.awaitFinished(deadline);
        }

        stopped.close();
    }

    /**
     * Attaches the inspector to a target while the server runs: detaches the previous target, creates the execution contexts, attaches the
     * debugger and sends the new contexts and scripts to the sessions. The target's machine must be debuggable.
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

            this.promises.failAll(DETACHED_MESSAGE);
            this.debugger.attach(attached);

            for (InspectorSession session : this.sessions) {
                session.onTargetAttached(attached);
            }

            LOGGER.info("DEVTOOLS CONSOLE: {0}: {1}", target.getName(), this.findFrontendUrl());

            return true;
        }
    }

    /**
     * Detaches the inspector from a target if it is attached to it: the sessions remove its contexts and objects, and its pause resumes.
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

            this.promises.failAll(DETACHED_MESSAGE);
        }

        this.debugger.detach();
    }

    /**
     * Runs the queued requests on the host's thread between the calls of the attached target's machine, and answers the requests whose awaited
     * promises are settled. Without an attached target only the requests of the added domains run. A request that arrives during the call runs
     * in the next call.
     */
    public void runRequests() {
        for (InspectorTask task : List.copyOf(this.tasks)) {
            InspectedTarget target = this.inspected;

            if ((target != null || !task.isScriptTask()) && this.tasks.remove(task)) {
                task.run(target);
            }
        }

        InspectedTarget current = this.inspected;

        if (current != null) {
            this.promises.answerSettled(current);
        }
    }

    /**
     * Reports an error that ended a machine call of a target while code after an {@code await} ran. Does nothing if the inspector is not
     * attached to the target. The next {@link #runRequests} answers all requests whose promise is pending ({@code awaitPromise}) with the
     * error, except those whose promises are settled by then.
     *
     * @param target    the target
     * @param exception the error of the call
     */
    public void failAwaited(@NotNull ScriptInspectorTarget target, @NotNull ScriptException exception) {
        InspectedTarget current = this.inspected;

        if (current != null && current.getTarget() == target) {
            this.promises.markStopped(String.valueOf(exception.getMessage()));
        }
    }

    /**
     * Runs the queued requests to the script machine within a pause of the debugger. The requests of the added domains remain in the queue.
     *
     * @param target the attached target
     */
    void runScriptTasks(@NotNull InspectedTarget target) {
        for (InspectorTask task : List.copyOf(this.tasks)) {
            if (task.isScriptTask() && this.tasks.remove(task)) {
                task.run(target);
            }
        }
    }

    /**
     * Adds a request to the script machine, which runs when the host runs the requests, or at once within the pause if the machine is
     * paused.
     *
     * @param task the request
     */
    void queue(@NotNull InspectorScriptTask task) {
        this.tasks.add(task);

        InspectedTarget current = this.inspected;

        if (current != null && current.getDebugger().isPaused()) {
            try {
                current.getDebugger().runInPause(() -> this.runScriptTasks(current));
            } catch (IllegalStateException exception) {
                // The machine closed during the pause; the request times out.
            }
        }
    }

    /**
     * Adds a request of an added domain, which runs when the host runs the requests.
     *
     * @param domain  the domain
     * @param request the request
     */
    void queue(@NotNull ScriptInspectorDomain domain, @NotNull ScriptInspectorRequest request) {
        this.tasks.add(new DomainTask(domain, request));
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
     * Removes a closed session and its breakpoints, and queues the release of its script objects. A pause resumes if no session has the debugger
     * enabled.
     *
     * @param session the session
     */
    void removeSession(@NotNull InspectorSession session) {
        this.sessions.remove(session);
        this.debugger.removeBreakpoints(session);

        if (this.inspected != null) {
            this.tasks.add(new ReleaseTask(session));
        }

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

        String line = createLogLine(current.getDefaultContext().getId(), findLogType(level), text);

        for (InspectorSession session : this.sessions) {
            if (session.isRuntimeEnabled()) {
                session.sendLogLine(line);
            }
        }
    }

    /**
     * Creates the console message with the number of console messages that were dropped for a connection.
     *
     * @param count the number of dropped messages
     * @return the event, as JSON
     */
    @NotNull String createDroppedLinesMessage(int count) {
        InspectedTarget current = this.inspected;

        return createLogLine(current == null ? 0 : current.getDefaultContext().getId(), WARNING_TYPE, count + " older log lines were dropped");
    }

    /**
     * Sends an uncaught script error of a target to the sessions as an exception, in its default execution context, while the inspector is
     * attached to the target. The stack is sent without the frames of the host's files.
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

        String event = createEvent("Runtime.exceptionThrown", parameters);

        for (InspectorSession session : this.sessions) {
            if (session.isRuntimeEnabled()) {
                session.sendText(event);
            }
        }
    }

    /**
     * Describes a script error of the attached target for the answer of an added domain, in the form in which {@code Runtime.evaluate} describes
     * an error ({@code exceptionDetails}), without the frames of the host's files.
     *
     * @param exception the script error
     * @return the exception details, of JSON values as in {@link ScriptInspectorRequest#reply}
     * @throws IllegalStateException if no target is attached
     */
    public @NotNull Map<@NotNull String, @Nullable Object> createExceptionDetails(@NotNull ScriptException exception) {
        InspectedTarget current = this.inspected;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The inspector {0} is attached to no target.", this.name);
        }

        return this.logObjects.createExceptionDetails(current, exception);
    }

    /**
     * Sends an event of an added domain to the connections that have the domain enabled.
     *
     * @param domain     the domain
     * @param event      the name of the event without the domain
     * @param parameters the parameters of the event, of JSON values as in {@link ScriptInspectorRequest#reply}
     * @throws IllegalArgumentException if the domain was not added or the parameters contain another value
     */
    public void sendEvent(@NotNull ScriptInspectorDomain domain, @NotNull String event, @NotNull Map<@NotNull String, @Nullable Object> parameters) {
        String domainName = domain.getName();

        if (this.domains.get(domainName) != domain) {
            throw Exceptions.newIllegalArgumentException("The domain {0} was not added to the inspector.", domainName);
        }

        String message = createEvent(domainName + "." + event, parameters);

        for (InspectorSession session : this.sessions) {
            if (session.isDomainEnabled(domainName)) {
                session.sendText(message);
            }
        }
    }
}

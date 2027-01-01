package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a domain that a host adds to the Chrome DevTools Protocol of a {@link ScriptInspector}: a named group of methods, which a client
 * calls as {@code <domain>.<method>}, and of events ({@link ScriptInspector#sendEvent}).
 * <p>
 * The inspector answers the methods {@code enable} and {@code disable}. A connection receives the events of the domain only while the domain is
 * enabled for it.
 */
public interface ScriptInspectorDomain {
    /**
     * @return the name of the domain, the text before the dot of its methods and events
     */
    @NotNull String getName();

    /**
     * Handles a request on the thread that calls {@link ScriptInspector#runRequests()}, never within a pause of the debugger. The requests of
     * a connection are handled in the order in which they were sent. The request may be answered later and from any thread.
     * A {@link RuntimeException} other than {@link ScriptInspectorParameterException} is logged and answered with an error that has its message.
     *
     * @param request the request
     * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
     */
    void handleRequest(@NotNull ScriptInspectorRequest request);
}

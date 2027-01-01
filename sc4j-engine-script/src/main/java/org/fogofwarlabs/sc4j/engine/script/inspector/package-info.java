/**
 * Defines the script inspector of the engine: a server on {@code 127.0.0.1} that provides Chrome and Edge DevTools with a console and a debugger
 * for a debuggable script machine through the {@code Runtime} and {@code Debugger} domains of the Chrome DevTools Protocol over WebSocket.
 * <p>
 * A host creates a {@link org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector}, starts its server and attaches the machine it
 * exposes ({@link org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorTarget}): its name, its script files, the execution contexts
 * that console code runs in ({@link org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorContext}) and the files of the host's own
 * code. Console requests run on the host's thread between the calls of the machine, or within a pause of the machine's debugger. A host can
 * add domains to the protocol ({@link org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain}), which need no machine. The
 * inspector needs no game, network or user interface. A host whose participants run the same script in step exposes a machine only where
 * console code cannot make the participants differ, and runs the machine on the debug build only while it may inspect it.
 */
package org.fogofwarlabs.sc4j.engine.script.inspector;

/**
 * Defines the script console of the engine: a script machine that runs the code of the clients of a
 * {@link org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector}.
 * <p>
 * An owner opens a {@link org.fogofwarlabs.sc4j.engine.script.console.ScriptConsole} with one or more
 * {@link org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi} instances, which define its namespaces and preludes. The console sends
 * events of the owner to script listeners, tests script conditions and settles the promises of its operations. The state of its machine is not
 * part of a game state, save, replay, snapshot or state hash.
 */
package org.fogofwarlabs.sc4j.engine.script.console;

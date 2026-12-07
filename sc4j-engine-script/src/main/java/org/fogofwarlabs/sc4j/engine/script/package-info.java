/**
 * Defines the script host of the engine: JavaScript run by QuickJS compiled to WebAssembly on wasmtime, deterministic on every platform. A
 * process opens one {@link org.fogofwarlabs.sc4j.engine.script.ScriptRuntime}, which creates script machines
 * ({@link org.fogofwarlabs.sc4j.engine.script.ScriptMachine}): one QuickJS runtime and context each, whose whole heap lies in the linear
 * memory of its own store.
 * <p>
 * The owner of a machine evaluates code and calls global functions; scripts call host functions
 * ({@link org.fogofwarlabs.sc4j.engine.script.ScriptFunction}) and name host objects by handles
 * ({@link org.fogofwarlabs.sc4j.engine.script.ScriptHandles}), never by references. Every call runs under a budget: a step limit and a soft
 * fuel limit, which end the call cleanly ({@link org.fogofwarlabs.sc4j.engine.script.ScriptBudgetException}), and a hard fuel limit, which
 * traps ({@link org.fogofwarlabs.sc4j.engine.script.ScriptTrapException}) and returns the machine to its recovery point. A machine captures and
 * restores its whole state in memory ({@link org.fogofwarlabs.sc4j.engine.script.ScriptSnapshot}) and takes part in the state snapshots and
 * state hashes of a game.
 */
package org.fogofwarlabs.sc4j.engine.script;

/**
 * Defines the script host of the engine: JavaScript run by QuickJS compiled to WebAssembly on wasmtime, deterministic on every platform. An
 * owner, such as a mod from its {@code load} to its {@code close}, opens a {@link org.fogofwarlabs.sc4j.engine.script.ScriptRuntime}, which
 * creates script machines ({@link org.fogofwarlabs.sc4j.engine.script.ScriptMachine}): one QuickJS runtime and context each, whose whole heap
 * lies in the linear memory of its own store, and one per game or isolated mod.
 * <p>
 * The owner of a machine evaluates code and calls global functions; scripts call host functions
 * ({@link org.fogofwarlabs.sc4j.engine.script.ScriptFunction}) and name host objects by handles
 * ({@link org.fogofwarlabs.sc4j.engine.script.ScriptHandles}), never by references. Every value between host and script follows one rule
 * (Java {@code null} for {@code undefined}, {@link org.fogofwarlabs.sc4j.engine.script.ScriptNull} for {@code null}, plain arrays and
 * objects as lists and maps). A {@link org.fogofwarlabs.sc4j.engine.script.ScriptApiDefinition} holds host functions in namespaces
 * ({@link org.fogofwarlabs.sc4j.engine.script.ScriptNamespace}) with script code of the host, and installs them on any machine. Every call
 * runs under a budget ({@link org.fogofwarlabs.sc4j.engine.script.ScriptBudget}): a step limit and a soft fuel limit, which end the call
 * cleanly ({@link org.fogofwarlabs.sc4j.engine.script.ScriptBudgetException}), and a hard fuel limit, which traps
 * ({@link org.fogofwarlabs.sc4j.engine.script.ScriptTrapException}) and returns the machine to its recovery point.
 * <p>
 * State: a machine that is part of a game takes part in the game's state snapshots and state hashes, which is how the game rolls it back; a
 * machine kept outside a game captures and restores its state in memory with a
 * {@link org.fogofwarlabs.sc4j.engine.script.ScriptSnapshot}.
 */
package org.fogofwarlabs.sc4j.engine.script;

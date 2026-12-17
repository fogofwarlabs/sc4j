/**
 * Defines commands, the only input to the simulation: the command type with its payload codec and effect, the payload input and output,
 * the registry of a command stream and the surrender command ({@link org.fogofwarlabs.sc4j.engine.command.SurrenderCommandType}).
 * <p>
 * The engine's sessions decode a command from outside this machine before any tick runs it and refuse a malformed one
 * ({@link org.fogofwarlabs.sc4j.engine.command.CommandRegistry#readCommand}). A command that throws when it executes fails the game.
 */
package org.fogofwarlabs.sc4j.engine.command;

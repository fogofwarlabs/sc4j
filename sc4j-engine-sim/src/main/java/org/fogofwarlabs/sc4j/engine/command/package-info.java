/**
 * Defines commands, the only input to the simulation: the command type with the codec of its payload and its effect, the payload input and
 * output, the registry of the types of a command stream, and the surrender command, which belongs to no system
 * ({@link org.fogofwarlabs.sc4j.engine.command.SurrenderCommandType}). A command from outside this machine is decoded and refused when malformed
 * before any tick runs it ({@link org.fogofwarlabs.sc4j.engine.command.CommandRegistry#readCommand}); a command that throws when it executes
 * fails the game.
 * <p>
 * The refusal of malformed commands is the rule of the engine's sessions: their network turns, rollback inputs and engine replay files. A mod
 * that runs a turn protocol of its own keeps that protocol's rule for a record that does not parse (for example ending the turn's records at
 * it), since refusing a turn that its other peers accept would desync it from them; it still decodes the records before the tick runs them.
 */
package org.fogofwarlabs.sc4j.engine.command;

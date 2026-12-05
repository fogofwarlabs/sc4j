/**
 * Defines the computer player framework: the computer player system that runs one controller per computer slot in a tick phase at its
 * decision interval, the controller of a computer player, which acts through the player actions
 * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}) like a player's commands, and the engine default system and controller. The default
 * controller is composed of strategies ({@link org.fogofwarlabs.sc4j.engine.computer.EconomyStrategy},
 * {@link org.fogofwarlabs.sc4j.engine.computer.BuildStrategy}, {@link org.fogofwarlabs.sc4j.engine.computer.ResearchStrategy},
 * {@link org.fogofwarlabs.sc4j.engine.computer.ArmyStrategy}) over a {@link org.fogofwarlabs.sc4j.engine.computer.ComputerContext}, which knows
 * what the player sees; a game replaces any strategy with its own.
 */
package org.fogofwarlabs.sc4j.engine.computer;

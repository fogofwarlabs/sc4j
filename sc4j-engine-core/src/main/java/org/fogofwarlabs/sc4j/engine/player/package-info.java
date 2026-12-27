/**
 * Defines the player identity of a running game, {@link org.fogofwarlabs.sc4j.engine.player.Player}: the object every engine API names a player
 * with, and {@link org.fogofwarlabs.sc4j.engine.player.PlayerSet}, a set of the players of a game sized to its player count. The setup of a
 * player (controller, team, colour) is {@code engine.game.PlayerSlot} with its {@code engine.game.Team}; the relations between players and the
 * outcome of each player are owned by the game ({@code engine.game.PlayerRelations}, {@code engine.game.GameOutcome}).
 */
package org.fogofwarlabs.sc4j.engine.player;

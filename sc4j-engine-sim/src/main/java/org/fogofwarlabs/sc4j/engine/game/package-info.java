/**
 * Defines the game: {@link org.fogofwarlabs.sc4j.engine.game.Game}, the composition root of one running simulation, the
 * {@link org.fogofwarlabs.sc4j.engine.game.GameDefinition} a mod registers for all its games, the nominal
 * {@link org.fogofwarlabs.sc4j.engine.game.TickRate} and the {@link org.fogofwarlabs.sc4j.engine.game.GameSetup} of one game.
 * <p>
 * The rules live in the systems ({@code game.system}) and tick phases ({@code game.tick}). The game owns the player relations
 * ({@link org.fogofwarlabs.sc4j.engine.game.PlayerRelations}), the game outcome ({@link org.fogofwarlabs.sc4j.engine.game.GameOutcome}) and
 * the unit lifecycle ({@code engine.lifecycle}).
 */
package org.fogofwarlabs.sc4j.engine.game;

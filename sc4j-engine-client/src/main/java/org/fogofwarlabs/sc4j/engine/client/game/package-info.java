/**
 * Holds the engine default in-game screen and the client helpers of a running game: the
 * {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen} shows a headless {@link org.fogofwarlabs.sc4j.engine.session.GameSession}
 * through its read-only view as a composition root over parts, each a contract with an engine default a game swaps through the screen's
 * {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen.Builder}, each by a factory that creates it from a
 * {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen.PartContext}: the camera driver, the
 * {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenSelection} ({@link org.fogofwarlabs.sc4j.engine.client.game.StandardScreenSelection}), the
 * command issuer ({@link org.fogofwarlabs.sc4j.engine.client.command.StandardCommandIssuer}), the world view, the HUD layer, the
 * {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenNotices} of the HUD listener
 * ({@link org.fogofwarlabs.sc4j.engine.client.game.StandardScreenNotices}), the input route
 * ({@link org.fogofwarlabs.sc4j.engine.client.game.ScreenInput}), the {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenPointer} whose
 * position the parts follow (the input route by default) and the {@link org.fogofwarlabs.sc4j.engine.client.game.CursorResolver}.
 */
package org.fogofwarlabs.sc4j.engine.client.game;

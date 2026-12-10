/**
 * Holds the engine default in-game screen, {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen}, and its parts.
 * <p>
 * The screen shows a headless {@link org.fogofwarlabs.sc4j.engine.session.GameSession} through its read-only view. Each part is a contract
 * with an engine default that a game replaces through {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen.Builder} by a factory over
 * {@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen.PartContext}: the camera driver,
 * {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenSelection}, the command issuer, the world view, the HUD layer,
 * {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenNotices}, {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenInput},
 * {@link org.fogofwarlabs.sc4j.engine.client.game.ScreenPointer} and {@link org.fogofwarlabs.sc4j.engine.client.game.CursorResolver}.
 */
package org.fogofwarlabs.sc4j.engine.client.game;

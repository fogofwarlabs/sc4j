/**
 * Holds the engine default HUD of an RTS client.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.client.hud.HudLayer} holds one {@link org.fogofwarlabs.sc4j.engine.client.hud.HudPart} per role and places
 * the parts by a {@link org.fogofwarlabs.sc4j.engine.client.hud.HudLayout}. The engine widgets fill the roles by default; a game fills a role with
 * a widget of its own or with a {@link org.fogofwarlabs.sc4j.engine.client.hud.HudArea} its own renderer draws. The widgets read the game through a
 * {@link org.fogofwarlabs.sc4j.engine.client.view.GameView} and issue commands through a
 * {@link org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer}.
 */
package org.fogofwarlabs.sc4j.engine.client.hud;

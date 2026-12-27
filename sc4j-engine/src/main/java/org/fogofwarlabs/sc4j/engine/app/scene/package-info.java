/**
 * Holds the engine default client of a mod that registered its games and no client
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.StandardClientFactory}): the main menu, the skirmish setup, the loading scene, the game, network
 * game ({@link org.fogofwarlabs.sc4j.engine.app.scene.NetworkGameScene}) and replay scenes over a shared
 * {@link org.fogofwarlabs.sc4j.engine.app.scene.SessionScene}, the local game scene a mod's own scenes extend
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.LocalGameScene}) and the loading scene they extend
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.LoadingScene}), the room lists of the local network and of Beacon.Link
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.LanScene}, {@link org.fogofwarlabs.sc4j.engine.app.scene.LinkScene}) and their rooms
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.RoomScene}), the outcome scene, the options popup, the prompts
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.StandardPrompt}), the code-built dialogs they share
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.MenuLayerBuilder}) and the shared services
 * ({@link org.fogofwarlabs.sc4j.engine.app.scene.StandardClient}). How they look is the mod's
 * {@link org.fogofwarlabs.sc4j.engine.app.scene.ClientLook}: font, theme, names, the world of a game screen, the command card, sounds and
 * pictures, by default the {@link org.fogofwarlabs.sc4j.engine.app.scene.StandardLook} without pictures.
 */
package org.fogofwarlabs.sc4j.engine.app.scene;

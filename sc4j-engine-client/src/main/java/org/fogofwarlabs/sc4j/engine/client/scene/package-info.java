/**
 * Defines the scenes of a client: a {@link org.fogofwarlabs.sc4j.engine.client.scene.Scene} is one screen (a menu, a lobby, the game view) with its
 * own open, update, draw and close; the {@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher} holds the current scene, switches scenes on
 * request (at the next frame, optionally through a {@link org.fogofwarlabs.sc4j.engine.client.scene.SceneTransition}) and lets a scene cover the
 * current scene for a while, which stays open under it; popups and dialogs over a scene are layers of the
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack}. A {@link org.fogofwarlabs.sc4j.engine.client.scene.LoadingService} runs
 * {@link org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask}s in time slices while a loading screen draws their title and progress.
 */
package org.fogofwarlabs.sc4j.engine.client.scene;

/**
 * Holds the scenes of a client: a {@link org.fogofwarlabs.sc4j.engine.client.scene.Scene} is one screen with its own open, update, draw and close;
 * the {@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher} holds the current scene, switches scenes at the next frame, optionally through
 * a {@link org.fogofwarlabs.sc4j.engine.client.scene.SceneTransition}, and lets a scene cover the current one. A
 * {@link org.fogofwarlabs.sc4j.engine.client.scene.LoadingService} runs {@link org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask}s in time
 * slices, such as the tasks a scene queues when a loading scene prepares it ({@link org.fogofwarlabs.sc4j.engine.client.scene.Scene#prepare}).
 */
package org.fogofwarlabs.sc4j.engine.client.scene;

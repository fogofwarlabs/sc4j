/**
 * Holds the world camera of a client: the {@link org.fogofwarlabs.sc4j.engine.client.camera.Camera} (position, zoom and zoom limits, kept inside the
 * map) whose one view state is its {@link org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform} (screen area, position and zoom, both directions
 * between world and screen), its slash commands ({@link org.fogofwarlabs.sc4j.engine.client.camera.CameraCommands}), the camera scroll
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.CameraScroll} by keys and screen edges at a
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.ScrollRate} (the engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate}) that a screen's camera driver
 * ({@link org.fogofwarlabs.sc4j.engine.client.camera.CameraDriver}, the engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.StandardCameraDriver}) runs from its bound scroll keys
 * ({@link org.fogofwarlabs.sc4j.engine.client.camera.ScrollDirection}) and the pointer, and the camera slots and alert position
 * ({@link org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps}). All of them move a {@link org.fogofwarlabs.sc4j.engine.client.camera.CameraControl}:
 * the engine camera or a game's own. Stepped and scripted camera moves are in {@code camera.scripted}.
 */
package org.fogofwarlabs.sc4j.engine.client.camera;

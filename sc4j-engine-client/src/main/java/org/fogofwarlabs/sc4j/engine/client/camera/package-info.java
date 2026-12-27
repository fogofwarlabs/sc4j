/**
 * Holds the world camera of a client: the {@link org.fogofwarlabs.sc4j.engine.client.camera.Camera} with its
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform}, the {@link org.fogofwarlabs.sc4j.engine.client.camera.CameraScroll} by keys
 * and screen edges at a {@link org.fogofwarlabs.sc4j.engine.client.camera.ScrollRate}, the
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.CameraDriver} that runs it, the {@link org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps}
 * and the {@link org.fogofwarlabs.sc4j.engine.client.camera.CameraCommands}, and the
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.CameraFollow} that keeps a unit in the center. All of them move a
 * {@link org.fogofwarlabs.sc4j.engine.client.camera.CameraControl}. Stepped and scripted camera moves are in {@code camera.scripted}.
 */
package org.fogofwarlabs.sc4j.engine.client.camera;

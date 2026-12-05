/**
 * Holds the GLFW window system of the LWJGL platform: the host ({@link org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwClientHost}), its
 * windows with their OpenGL contexts, shared contexts and gamma control, the window input, key codes, cursors and the Windows input method.
 * <p>
 * Internal ({@code @ApiStatus.Internal}): not part of the engine API ({@code docs/api-policy.md}); it may change or disappear in any version
 * without notice. Clients reach it through {@link org.fogofwarlabs.sc4j.engine.client.host.ClientHost} and
 * {@link org.fogofwarlabs.sc4j.engine.client.host.HostWindow}.
 */
@ApiStatus.Internal
package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.jetbrains.annotations.ApiStatus;

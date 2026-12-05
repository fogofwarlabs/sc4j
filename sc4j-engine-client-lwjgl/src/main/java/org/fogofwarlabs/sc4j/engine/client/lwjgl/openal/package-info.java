/**
 * Holds the OpenAL audio device of the LWJGL platform: {@link org.fogofwarlabs.sc4j.engine.client.lwjgl.openal.OpenAlAudioDevice}, on the
 * system output or on a loopback device that renders into memory.
 * <p>
 * Internal ({@code @ApiStatus.Internal}): not part of the engine API ({@code docs/api-policy.md}); it may change or disappear in any version
 * without notice. Mods play sound through {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice}, opened by the client platform.
 */
@ApiStatus.Internal
package org.fogofwarlabs.sc4j.engine.client.lwjgl.openal;

import org.jetbrains.annotations.ApiStatus;

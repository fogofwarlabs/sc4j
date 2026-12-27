/**
 * Holds the Ogg Vorbis sound codec of the LWJGL platform on {@code stb_vorbis} ({@link org.fogofwarlabs.sc4j.engine.client.lwjgl.stb.VorbisCodec})
 * and its outline font on {@code stb_truetype} ({@link org.fogofwarlabs.sc4j.engine.client.lwjgl.stb.StbOutlineFont}).
 * <p>
 * Internal ({@code @ApiStatus.Internal}): not part of the engine API ({@code docs/api-policy.md}); it may change or disappear in any version
 * without notice. Clients decode through {@link org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform#getSoundCodecs()} and read fonts
 * through {@link org.fogofwarlabs.sc4j.engine.resource.text.OutlineFontReader}.
 */
@ApiStatus.Internal
package org.fogofwarlabs.sc4j.engine.client.lwjgl.stb;

import org.jetbrains.annotations.ApiStatus;

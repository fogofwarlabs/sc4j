/**
 * Defines the engine video: the {@link org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder} of the client platform that opens in-memory
 * clips, the {@link org.fogofwarlabs.sc4j.engine.client.video.VideoStream} that decodes a clip to RGBA frames and PCM samples, the
 * {@link org.fogofwarlabs.sc4j.engine.client.video.VideoClip} that holds a whole decoded clip, and the
 * {@link org.fogofwarlabs.sc4j.engine.client.video.VideoClipDecoder} that decodes whole clips.
 */
@OpenToMods("Decodes bytes in memory.")
package org.fogofwarlabs.sc4j.engine.client.video;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;

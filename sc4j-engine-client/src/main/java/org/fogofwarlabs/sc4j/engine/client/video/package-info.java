/**
 * Defines the engine video: the {@link org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder} of the client platform that opens in-memory
 * clips, the {@link org.fogofwarlabs.sc4j.engine.client.video.VideoStream} that decodes a clip to RGBA frames and PCM samples, frame by frame or
 * by playback time; the {@link org.fogofwarlabs.sc4j.engine.client.video.VideoClip} that holds a whole decoded clip with the display time of
 * each frame; and the {@link org.fogofwarlabs.sc4j.engine.client.video.VideoClipDecoder} that decodes whole clips. The desktop platform decodes
 * WebM clips with FFmpeg (module {@code sc4j-engine-client-ffmpeg}).
 */
package org.fogofwarlabs.sc4j.engine.client.video;

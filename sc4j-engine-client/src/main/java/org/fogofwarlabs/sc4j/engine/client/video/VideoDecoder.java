package org.fogofwarlabs.sc4j.engine.client.video;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Opens in-memory video clips as {@link VideoStream}s. The client platform provides one ({@link ClientPlatform#getVideoDecoder}).
 */
@FunctionalInterface
public interface VideoDecoder {
    /**
     * The decoder of a platform without video, which opens no clip.
     */
    @NotNull VideoDecoder NONE = (clip, withAudio) -> {
        throw Exceptions.newIOException("The client platform decodes no video.");
    };

    /**
     * Opens a clip.
     *
     * @param clip      the clip bytes
     * @param withAudio whether the audio track is decoded ({@link VideoStream#readAudio})
     * @return the open stream, positioned before its first frame, closed by the caller
     * @throws IOException if the decoder is not available, or the clip cannot be opened or has no decodable video stream
     */
    @NotNull VideoStream open(byte @NotNull [] clip, boolean withAudio) throws IOException;
}

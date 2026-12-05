package org.fogofwarlabs.sc4j.engine.client.video;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Decodes a whole clip into a {@link VideoClip}, for short clips that play from memory (portraits, animated icons). A client reads clips
 * through the platform's {@link VideoDecoder} ({@link #of}); tests give their own.
 */
@FunctionalInterface
public interface VideoClipDecoder {
    /**
     * Creates a {@link VideoClipDecoder} instance that opens a clip with a video decoder without audio and reads it with {@link VideoClip#read}.
     *
     * @param decoder the video decoder
     * @return the created {@link VideoClipDecoder} instance
     */
    static @NotNull VideoClipDecoder of(@NotNull VideoDecoder decoder) {
        return clip -> {
            try (VideoStream stream = decoder.open(clip, false)) {
                return VideoClip.read(stream);
            }
        };
    }

    /**
     * Decodes a whole clip.
     *
     * @param clip the clip file contents
     * @return the decoded clip
     * @throws IOException if the clip cannot be decoded
     */
    @NotNull VideoClip decode(byte @NotNull [] clip) throws IOException;
}

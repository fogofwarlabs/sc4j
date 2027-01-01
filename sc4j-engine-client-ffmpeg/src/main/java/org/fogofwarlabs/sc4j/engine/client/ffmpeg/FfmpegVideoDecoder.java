package org.fogofwarlabs.sc4j.engine.client.ffmpeg;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.client.video.VideoStream;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Opens in-memory WebM and Matroska video clips with FFmpeg through the JavaCPP presets. The video is VP8, VP9 or AV1, the audio Vorbis, Opus or
 * FLAC. VP8 and VP9 video keeps its alpha plane. A clip opens no other file and no network address. The FFmpeg libraries load with the first clip.
 */
public final class FfmpegVideoDecoder implements VideoDecoder {
    /**
     * Creates a {@link FfmpegVideoDecoder} instance.
     */
    public FfmpegVideoDecoder() {
    }

    /**
     * Opens a clip.
     *
     * @param clip      the clip bytes
     * @param withAudio whether the audio track is decoded ({@link VideoStream#readAudio})
     * @return the open stream, positioned before its first frame, closed by the caller
     * @throws IOException if the FFmpeg libraries cannot be loaded, or the clip cannot be opened or has no decodable video stream
     */
    @Override
    public @NotNull VideoStream open(byte @NotNull [] clip, boolean withAudio) throws IOException {
        try {
            return new FfmpegVideoStream(clip, withAudio);
        } catch (LinkageError error) {
            throw Exceptions.newIOException(error, "The FFmpeg libraries cannot be loaded: {0}", error);
        }
    }
}

package org.fogofwarlabs.sc4j.engine.client.video;

import org.fogofwarlabs.sc4j.engine.client.audio.AudioStream;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.Nullable;

/**
 * Decodes an in-memory video clip to RGBA frames of {@code width * height * 4} bytes, rows top to bottom, with the clip's alpha plane where it
 * has one.
 * <p>
 * {@link #readNextLoopedFrame()} loops and {@link #readNextFrame()} stops at the end. Timed playback uses {@link #readFrameAt(long)} and the
 * optional audio of {@link #readAudio(long)}, whose clips an {@link AudioStream} queues.
 * <p>
 * {@link VideoDecoder#open} opens a stream; the caller closes it.
 */
public interface VideoStream extends AutoCloseable {
    /**
     * @return the frame width in pixels
     */
    int getWidth();

    /**
     * @return the frame height in pixels
     */
    int getHeight();

    /**
     * @return the frame period in milliseconds from the stream frame rate
     */
    long getFrameMillis();

    /**
     * @return the presentation time in milliseconds of the frame last read by {@link #readNextFrame} or {@link #readNextLoopedFrame}, {@code -1} if none
     */
    long getLastFrameMillis();

    /**
     * @return the audio channels of {@link #readAudio} ({@code 1} or {@code 2}), or {@code 0} without audio
     */
    int getAudioChannels();

    /**
     * @return the audio sample rate in hertz, or {@code 0} without audio
     */
    int getAudioSampleRate();

    /**
     * @return {@code true} if every frame has been returned by {@link #readFrameAt}, {@code false} otherwise
     */
    boolean isFinished();

    /**
     * Reads ahead until the audio is decoded up to a time and returns the samples decoded since the last call, in the format of
     * {@link #getAudioSampleRate} and {@link #getAudioChannels}.
     *
     * @param untilMillis the time the audio should reach
     * @return the samples, or {@code null} if none were decoded
     */
    @Nullable SoundClip readAudio(long untilMillis);

    /**
     * Decodes the frame that is due at a time: the last frame whose presentation time is not later.
     *
     * @param millis the playback time
     * @return the RGBA pixels of a new frame, or {@code null} if the shown frame stays
     */
    byte @Nullable [] readFrameAt(long millis);

    /**
     * Decodes the next frame, starting over at the end of the clip.
     *
     * @return the RGBA pixels, or {@code null} if the clip has no decodable frame
     */
    byte @Nullable [] readNextLoopedFrame();

    /**
     * Decodes the next frame without starting over (whole-clip decoding).
     *
     * @return the RGBA pixels, or {@code null} at the end of the clip
     */
    byte @Nullable [] readNextFrame();

    /**
     * Closes the stream and releases its decoder resources. A stream is closed once.
     */
    @Override
    void close();
}

package org.fogofwarlabs.sc4j.engine.client.video;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that a whole clip takes its frame durations from the gaps between presentation times, with the frame period for missing times and the
 * last frame, and that a clip decoder reads a stream whole.
 */
final class VideoClipTest {
    private static final int WIDTH = 2;
    private static final int HEIGHT = 1;
    private static final long FRAME_PERIOD = 40;
    private static final long FIRST_GAP = 30;
    private static final long SECOND_START = 30;
    private static final long NO_TIME = -1;

    /**
     * A stream that returns one-byte frames with the given presentation times.
     */
    private static final class TimedFrames implements VideoStream {
        private final long @NotNull [] times;

        private int next;
        private long lastTime;

        private TimedFrames(long @NotNull [] times) {
            this.times = times;

            this.next     = 0;
            this.lastTime = NO_TIME;
        }

        /**
         * @return the frame width in pixels
         */
        @Override
        public int getWidth() {
            return WIDTH;
        }

        /**
         * @return the frame height in pixels
         */
        @Override
        public int getHeight() {
            return HEIGHT;
        }

        /**
         * @return the frame period in milliseconds from the stream frame rate
         */
        @Override
        public long getFrameMilliseconds() {
            return FRAME_PERIOD;
        }

        /**
         * @return the presentation time of the frame last returned by {@link #readNextFrame} or {@link #readNextLoopedFrame} in milliseconds, or {@code -1} if the frame has none
         */
        @Override
        public long getLastFrameMilliseconds() {
            return this.lastTime;
        }

        /**
         * @return the audio channels of {@link #readAudio} ({@code 1} or {@code 2}), or {@code 0} without audio
         */
        @Override
        public int getAudioChannels() {
            return 0;
        }

        /**
         * @return the audio sample rate in hertz, or {@code 0} without audio
         */
        @Override
        public int getAudioSampleRate() {
            return 0;
        }

        /**
         * @return {@code true} if every frame has been returned by {@link #readFrameAt}, {@code false} otherwise
         */
        @Override
        public boolean isFinished() {
            return this.next == this.times.length;
        }

        /**
         * Reads ahead until the audio is decoded up to a time and returns the PCM decoded since the last call.
         *
         * @param untilMilliseconds the time the audio should reach
         * @return little-endian signed {@code 16}-bit interleaved samples, possibly empty
         */
        @Override
        public byte @NotNull [] readAudio(long untilMilliseconds) {
            return new byte[0];
        }

        /**
         * Decodes the frame that is due at a time: the last frame whose presentation time is not later.
         *
         * @param milliseconds the playback time
         * @return the RGBA pixels of a new frame, or {@code null} if the shown frame stays
         */
        @Override
        public byte @Nullable [] readFrameAt(long milliseconds) {
            return this.readNextFrame();
        }

        /**
         * Decodes the next frame, starting over at the end of the clip.
         *
         * @return the RGBA pixels, or {@code null} if the clip has no decodable frame
         */
        @Override
        public byte @Nullable [] readNextLoopedFrame() {
            return this.readNextFrame();
        }

        /**
         * Decodes the next frame without starting over (whole-clip decoding).
         *
         * @return the RGBA pixels, or {@code null} at the end of the clip
         */
        @Override
        public byte @Nullable [] readNextFrame() {
            if (this.next == this.times.length) {
                return null;
            }

            this.lastTime = this.times[this.next];

            return new byte[]{(byte) this.next++};
        }

        /**
         * Closes the stream and releases its decoder resources. A stream is closed once.
         */
        @Override
        public void close() {
        }
    }

    @Test
    void read_should_take_durations_from_presentation_gaps_and_the_frame_period() {
        VideoClip clip = VideoClip.read(new TimedFrames(new long[]{0, SECOND_START, NO_TIME, SECOND_START + FRAME_PERIOD}));

        Assertions.assertEquals(WIDTH, clip.getWidth());
        Assertions.assertEquals(HEIGHT, clip.getHeight());
        Assertions.assertEquals(4, clip.getFrameCount());
        Assertions.assertEquals(FIRST_GAP, clip.getDuration(0));
        Assertions.assertEquals(FRAME_PERIOD, clip.getDuration(1), "the next frame has no time");
        Assertions.assertEquals(FRAME_PERIOD, clip.getDuration(2), "the frame has no time");
        Assertions.assertEquals(FRAME_PERIOD, clip.getDuration(3), "the last frame");
        Assertions.assertEquals(FIRST_GAP + 3 * FRAME_PERIOD, clip.getTotalDuration());
        Assertions.assertArrayEquals(new byte[]{2}, clip.getFrame(2));
    }

    @Test
    void clip_decoder_reads_the_whole_stream_without_audio() throws IOException {
        boolean[] audio = {true};
        VideoClipDecoder decoder = VideoClipDecoder.of((bytes, withAudio) -> {
            audio[0] = withAudio;

            return new TimedFrames(new long[]{0, SECOND_START});
        });
        VideoClip clip = decoder.decode(new byte[0]);

        Assertions.assertEquals(2, clip.getFrameCount());
        Assertions.assertFalse(audio[0]);
    }

    @Test
    void none_decoder_opens_no_clip() {
        Assertions.assertThrows(IOException.class, () -> VideoDecoder.NONE.open(new byte[0], false));
    }
}

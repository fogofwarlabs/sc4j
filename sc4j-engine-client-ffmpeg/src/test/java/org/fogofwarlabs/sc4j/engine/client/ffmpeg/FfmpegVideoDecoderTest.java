package org.fogofwarlabs.sc4j.engine.client.ffmpeg;

import org.fogofwarlabs.sc4j.engine.client.video.VideoClip;
import org.fogofwarlabs.sc4j.engine.client.video.VideoClipDecoder;
import org.fogofwarlabs.sc4j.engine.client.video.VideoStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the FFmpeg video decoder on small clips: size, frame period, frames in order with their alpha, every column of a frame whose width
 * is not a multiple of eight, looping, timed playback, the audio track and its conversion from {@code 32}-bit samples, streams opened and
 * closed repeatedly or open at once, and whole-clip decoding.
 */
final class FfmpegVideoDecoderTest {
    private static final @NotNull FfmpegVideoDecoder DECODER = new FfmpegVideoDecoder();

    private static final int RGBA_BYTES = 4;
    private static final int RED = 0;
    private static final int GREEN = 1;
    private static final int BLUE = 2;
    private static final int ALPHA = 3;
    private static final int FULL = 255;
    /**
     * The largest difference of a decoded channel from the encoded value (VP8 is lossy).
     */
    private static final int CHANNEL_TOLERANCE = 8;

    private static final long BETWEEN_FIRST_FRAMES = 50;
    private static final long PAST_LAST_FRAME = 250;
    private static final long AUDIO_END = 300;

    private static final int STEREO = 2;

    /**
     * The streams of the lifetime checks: repeated open and close, and open at once.
     */
    private static final int ROUNDS = 8;
    private static final int OPEN_AT_ONCE = 8;

    private static void assertColor(byte @Nullable [] pixels, int red, int green, int blue, int alpha) {
        Assertions.assertNotNull(pixels);
        Assertions.assertEquals(VideoTestResources.COLOR_CLIP_SIZE * VideoTestResources.COLOR_CLIP_SIZE * RGBA_BYTES, pixels.length);

        int[] expected = {red, green, blue, alpha};

        for (int channel = RED; channel <= ALPHA; channel++) {
            int actual = Byte.toUnsignedInt(pixels[channel]);

            Assertions.assertTrue(Math.abs(actual - expected[channel]) <= CHANNEL_TOLERANCE, "channel " + channel + " is " + actual);
        }
    }

    @Test
    void open_should_read_size_frame_period_and_audio_format() throws IOException {
        try (VideoStream stream = DECODER.open(VideoTestResources.readColorClip(), true)) {
            Assertions.assertEquals(VideoTestResources.COLOR_CLIP_SIZE, stream.getWidth());
            Assertions.assertEquals(VideoTestResources.COLOR_CLIP_SIZE, stream.getHeight());
            Assertions.assertEquals(VideoTestResources.COLOR_CLIP_FRAME_MILLISECONDS, stream.getFrameMilliseconds());
            Assertions.assertEquals(1, stream.getAudioChannels());
            Assertions.assertEquals(VideoTestResources.COLOR_CLIP_SAMPLE_RATE, stream.getAudioSampleRate());
        }
    }

    @Test
    void open_should_skip_the_audio_track_when_not_asked() throws IOException {
        try (VideoStream stream = DECODER.open(VideoTestResources.readColorClip(), false)) {
            Assertions.assertEquals(0, stream.getAudioChannels());
            Assertions.assertEquals(0, stream.getAudioSampleRate());
            Assertions.assertEquals(0, stream.readAudio(AUDIO_END).length);
        }
    }

    @Test
    void open_should_reject_bytes_that_are_no_clip() {
        Assertions.assertThrows(IOException.class, () -> DECODER.open(new byte[]{1, 2, 3, 4}, false));
    }

    @Test
    void read_next_frame_should_return_the_frames_in_order_then_null() throws IOException {
        try (VideoStream stream = DECODER.open(VideoTestResources.readColorClip(), false)) {
            assertColor(stream.readNextFrame(), FULL, 0, 0, FULL);
            Assertions.assertEquals(0, stream.getLastFrameMilliseconds());

            assertColor(stream.readNextFrame(), 0, FULL, 0, FULL);
            Assertions.assertEquals(VideoTestResources.COLOR_CLIP_FRAME_MILLISECONDS, stream.getLastFrameMilliseconds());

            assertColor(stream.readNextFrame(), 0, 0, FULL, VideoTestResources.TRANSLUCENT_ALPHA);
            Assertions.assertNull(stream.readNextFrame());
        }
    }

    @Test
    void read_next_frame_should_fill_every_column_of_a_width_that_is_not_a_multiple_of_eight() throws IOException {
        int[][] colors = {{FULL, 0, 0}, {0, FULL, 0}, {0, 0, FULL}};

        try (VideoStream stream = DECODER.open(VideoTestResources.readWideColorClip(), false)) {
            Assertions.assertEquals(VideoTestResources.WIDE_COLOR_CLIP_WIDTH, stream.getWidth());

            for (int[] color : colors) {
                byte[] pixels = stream.readNextFrame();

                Assertions.assertNotNull(pixels);
                Assertions.assertEquals(VideoTestResources.WIDE_COLOR_CLIP_WIDTH * VideoTestResources.WIDE_COLOR_CLIP_HEIGHT * RGBA_BYTES,
                                        pixels.length);

                for (int pixel = 0; pixel < pixels.length / RGBA_BYTES; pixel++) {
                    int[] expected = {color[RED], color[GREEN], color[BLUE], FULL};

                    for (int channel = RED; channel <= ALPHA; channel++) {
                        int actual = Byte.toUnsignedInt(pixels[pixel * RGBA_BYTES + channel]);

                        Assertions.assertTrue(Math.abs(actual - expected[channel]) <= CHANNEL_TOLERANCE,
                                              "column " + pixel % VideoTestResources.WIDE_COLOR_CLIP_WIDTH + " row " +
                                              pixel / VideoTestResources.WIDE_COLOR_CLIP_WIDTH + " channel " + channel + " is " + actual);
                    }
                }
            }
        }
    }

    @Test
    void read_next_looped_frame_should_start_over_after_the_last_frame() throws IOException {
        try (VideoStream stream = DECODER.open(VideoTestResources.readColorClip(), false)) {
            for (int frame = 0; frame < VideoTestResources.COLOR_CLIP_FRAMES; frame++) {
                Assertions.assertNotNull(stream.readNextLoopedFrame());
            }

            assertColor(stream.readNextLoopedFrame(), FULL, 0, 0, FULL);
        }
    }

    @Test
    void read_frame_at_should_return_the_due_frame_and_keep_the_shown_one() throws IOException {
        try (VideoStream stream = DECODER.open(VideoTestResources.readColorClip(), true)) {
            assertColor(stream.readFrameAt(0), FULL, 0, 0, FULL);
            Assertions.assertNull(stream.readFrameAt(BETWEEN_FIRST_FRAMES));
            Assertions.assertFalse(stream.isFinished());

            assertColor(stream.readFrameAt(PAST_LAST_FRAME), 0, 0, FULL, VideoTestResources.TRANSLUCENT_ALPHA);
            Assertions.assertTrue(stream.isFinished());
        }
    }

    @Test
    void read_audio_should_return_mono_16_bit_samples_up_to_the_time() throws IOException {
        try (VideoStream stream = DECODER.open(VideoTestResources.readColorClip(), true)) {
            byte[] samples = stream.readAudio(AUDIO_END);

            Assertions.assertTrue(samples.length > 0);
            Assertions.assertEquals(0, samples.length % Short.BYTES);
            Assertions.assertEquals(0, stream.readAudio(AUDIO_END).length);
        }
    }

    @Test
    void read_audio_should_convert_32_bit_samples_to_16_bit() throws IOException {
        try (VideoStream stream = DECODER.open(VideoTestResources.readFlacClip(), true)) {
            Assertions.assertEquals(STEREO, stream.getAudioChannels());

            ShortBuffer samples = ByteBuffer.wrap(stream.readAudio(AUDIO_END)).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();

            Assertions.assertTrue(samples.remaining() > 0);
            Assertions.assertEquals(0, samples.remaining() % STEREO);

            for (int index = 0; index < samples.remaining(); index++) {
                int expected = index % STEREO == 0 ? VideoTestResources.FLAC_CLIP_LEFT_SAMPLE : VideoTestResources.FLAC_CLIP_RIGHT_SAMPLE;

                Assertions.assertEquals(expected, samples.get(index), "sample " + index);
            }
        }
    }

    @Test
    void streams_open_decode_and_close_repeatedly() throws IOException {
        byte[] clip = VideoTestResources.readColorClip();

        for (int round = 0; round < ROUNDS; round++) {
            try (VideoStream stream = DECODER.open(clip, false)) {
                assertColor(stream.readNextLoopedFrame(), FULL, 0, 0, FULL);
            }
        }
    }

    @Test
    void streams_decode_while_open_at_once() throws IOException {
        byte[] clip = VideoTestResources.readColorClip();
        List<VideoStream> streams = new ArrayList<>();

        try {
            for (int index = 0; index < OPEN_AT_ONCE; index++) {
                VideoStream stream = DECODER.open(clip, false);

                streams.add(stream);

                assertColor(stream.readNextFrame(), FULL, 0, 0, FULL);
            }

            for (VideoStream stream : streams) {
                assertColor(stream.readNextFrame(), 0, FULL, 0, FULL);
            }
        } finally {
            for (VideoStream stream : streams) {
                stream.close();
            }
        }
    }

    @Test
    void clip_decoder_reads_every_frame_of_the_clip() throws IOException {
        VideoClip clip = VideoClipDecoder.of(DECODER).decode(VideoTestResources.readColorClip());

        Assertions.assertEquals(VideoTestResources.COLOR_CLIP_SIZE, clip.getWidth());
        Assertions.assertEquals(VideoTestResources.COLOR_CLIP_FRAMES, clip.getFrameCount());
        Assertions.assertEquals(VideoTestResources.COLOR_CLIP_FRAMES * VideoTestResources.COLOR_CLIP_FRAME_MILLISECONDS, clip.getTotalDuration());
    }
}

package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Checks that a streaming sound decodes its stream in parts on the decoder, one part at a time, plays them, loops, fades and closes itself and
 * its stream at the end or after a failure.
 */
final class StreamingSoundTest {
    private static final int SAMPLE_RATE = 1000;
    /**
     * The sample frames of one decoded part at the test sample rate.
     */
    private static final int CHUNK_FRAMES = (int) StreamingSound.CHUNK_MILLISECONDS;
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;
    private static final float DELTA = 1e-6f;

    /**
     * A mono stream of silent sample frames that counts its reads and rewinds and can fail at a read.
     */
    private static final class CountingStream implements SoundStream {
        private final int frameCount;
        private final int failingRead;

        private int frameIndex;
        private int reads;
        private int rewinds;
        private boolean closed;

        private CountingStream(int frameCount, int failingRead) {
            this.frameCount  = frameCount;
            this.failingRead = failingRead;

            this.frameIndex = 0;
            this.reads      = 0;
            this.rewinds    = 0;
            this.closed     = false;
        }

        /**
         * @return the number of sample frames per second
         */
        @Override
        public int getSampleRate() {
            return SAMPLE_RATE;
        }

        /**
         * @return the number of channels
         */
        @Override
        public int getChannelCount() {
            return 1;
        }

        /**
         * @return the number of sample frames of the stream
         */
        @Override
        public int getFrameCount() {
            return this.frameCount;
        }


        /**
         * Reads the next sample frames into the start of an array.
         *
         * @param samples    receives the samples
         * @param frameCount the most sample frames to read
         * @return the number of sample frames read, {@code 0} only at the end of the stream
         * @throws IOException at the failing read
         */
        @Override
        public int read(short @NotNull [] samples, int frameCount) throws IOException {
            this.reads++;

            if (this.reads == this.failingRead) {
                throw Exceptions.newIOException("Broken stream.");
            }

            int frames = Math.min(frameCount, this.frameCount - this.frameIndex);

            this.frameIndex += frames;

            return frames;
        }

        /**
         * Moves the stream back to the first sample frame.
         */
        @Override
        public void rewind() {
            this.frameIndex = 0;
            this.rewinds++;
        }


        /**
         * Closes the stream. Never throws.
         */
        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Holds the decode tasks until the test runs them.
     */
    private static final class HeldExecutor implements Executor {
        private final @NotNull List<@NotNull Runnable> tasks;

        private HeldExecutor() {
            this.tasks = new ArrayList<>();
        }

        /**
         * Holds a task.
         *
         * @param task the task
         */
        @Override
        public void execute(@NotNull Runnable task) {
            this.tasks.add(task);
        }

        private void runAll() {
            while (!this.tasks.isEmpty()) {
                this.tasks.removeFirst().run();
            }
        }
    }

    private static void advance(@NotNull AudioMixer mixer, long @NotNull [] time, long milliseconds) {
        time[0] += milliseconds * NANOSECONDS_PER_MILLISECOND;

        mixer.update(time[0] / NANOSECONDS_PER_MILLISECOND);
    }

    @Test
    void streaming_sound_should_decode_one_part_at_a_time_and_close_itself_and_its_stream_at_the_end() {
        long[] time = {0L};
        HeldExecutor decoder = new HeldExecutor();
        CountingStream stream = new CountingStream(CHUNK_FRAMES * 2 + 1, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            StreamingSound sound = mixer.createStreamingSound(mixer.getMasterBus(), stream, decoder);

            Assertions.assertEquals(1, decoder.tasks.size(), "the first part is decoded at once");
            Assertions.assertFalse(sound.isPlaying());

            mixer.update(0);

            Assertions.assertEquals(1, decoder.tasks.size(), "one part is decoded at a time");

            decoder.runAll();
            sound.start();
            decoder.runAll();
            advance(mixer, time, 1);
            decoder.runAll();
            advance(mixer, time, 1);
            decoder.runAll();

            Assertions.assertTrue(sound.isPlaying());
            Assertions.assertEquals(4, stream.reads, "three parts and the end");

            for (int step = 0; step < 4 && !sound.isClosed(); step++) {
                advance(mixer, time, StreamingSound.CHUNK_MILLISECONDS);
                decoder.runAll();
            }

            Assertions.assertTrue(sound.isClosed(), "the sound closes once its parts played");
            Assertions.assertFalse(sound.isFailed());
            Assertions.assertTrue(stream.closed);
        }
    }

    @Test
    void looping_streaming_sound_should_rewind_its_stream_and_fade_on_the_mixer_update() {
        long[] time = {0L};
        Executor direct = Runnable::run;
        CountingStream stream = new CountingStream(CHUNK_FRAMES / 2, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            StreamingSound sound = mixer.createStreamingSound(mixer.createBus(), stream, direct);

            sound.setLooping(true);
            sound.setGain(0.0f);
            sound.fadeTo(1.0f, 1000);
            sound.start();

            for (int step = 0; step < 10; step++) {
                advance(mixer, time, StreamingSound.CHUNK_MILLISECONDS / 2);
            }

            Assertions.assertTrue(sound.isPlaying());
            Assertions.assertTrue(stream.rewinds > 0, "a looping sound starts its stream again");
            Assertions.assertFalse(sound.isFading());
            Assertions.assertEquals(1.0f, sound.getGain(), DELTA);

            sound.close();
            sound.fadeTo(0.0f, 1000);

            Assertions.assertTrue(stream.closed);
            Assertions.assertFalse(sound.isPlaying());
            Assertions.assertFalse(sound.isFading(), "a closed sound takes the target gain without a fade");
            Assertions.assertEquals(0.0f, sound.getGain(), DELTA);
        }
    }

    @Test
    void streaming_sound_should_close_itself_after_a_failed_read() {
        long[] time = {0L};
        Executor direct = Runnable::run;
        CountingStream stream = new CountingStream(CHUNK_FRAMES * 10, 2);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            StreamingSound sound = mixer.createStreamingSound(mixer.getMasterBus(), stream, direct);

            sound.start();

            Assertions.assertTrue(sound.isFailed());

            advance(mixer, time, StreamingSound.CHUNK_MILLISECONDS + 1);

            Assertions.assertTrue(sound.isClosed(), "the part read before the failure played");
            Assertions.assertTrue(stream.closed);
        }
    }
}

package org.fogofwarlabs.sc4j.engine.client.audio;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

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
    private static final int CHUNK_FRAMES = (int) StreamingSound.CHUNK_MILLIS;
    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final float DELTA = 1e-6f;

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

    private static void advance(@NotNull AudioMixer mixer, long @NotNull [] time, long millis) {
        time[0] += millis * NANOS_PER_MILLI;

        mixer.update(time[0] / NANOS_PER_MILLI);
    }

    @Test
    void streaming_sound_should_decode_one_part_at_a_time_and_close_itself_and_its_stream_at_the_end() {
        long[] time = {0L};
        HeldExecutor decoder = new HeldExecutor();
        SoundStreamFixture stream = new SoundStreamFixture(SAMPLE_RATE, CHUNK_FRAMES * 2 + 1, 0);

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
            Assertions.assertEquals(4, stream.getReadCount(), "three parts and the end");

            for (int step = 0; step < 4 && !sound.isClosed(); step++) {
                advance(mixer, time, StreamingSound.CHUNK_MILLIS);
                decoder.runAll();
            }

            Assertions.assertTrue(sound.isClosed(), "the sound closes once its parts played");
            Assertions.assertFalse(sound.isFailed());
            Assertions.assertTrue(stream.isClosed());
        }
    }

    @Test
    void looping_streaming_sound_should_rewind_its_stream_and_fade_on_the_mixer_update() {
        long[] time = {0L};
        Executor direct = Runnable::run;
        SoundStreamFixture stream = new SoundStreamFixture(SAMPLE_RATE, CHUNK_FRAMES / 2, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            StreamingSound sound = mixer.createStreamingSound(mixer.createBus(), stream, direct);

            sound.setLooping(true);
            sound.setGain(0.0f);
            sound.fadeTo(1.0f, 1000);
            sound.start();

            for (int step = 0; step < 10; step++) {
                advance(mixer, time, StreamingSound.CHUNK_MILLIS / 2);
            }

            Assertions.assertTrue(sound.isPlaying());
            Assertions.assertTrue(stream.getRewindCount() > 0, "a looping sound starts its stream again");
            Assertions.assertFalse(sound.isFading());
            Assertions.assertEquals(1.0f, sound.getGain(), DELTA);

            sound.close();
            sound.fadeTo(0.0f, 1000);

            Assertions.assertTrue(stream.isClosed());
            Assertions.assertFalse(sound.isPlaying());
            Assertions.assertFalse(sound.isFading(), "a closed sound takes the target gain without a fade");
            Assertions.assertEquals(0.0f, sound.getGain(), DELTA);
        }
    }

    @Test
    void streaming_sound_should_close_itself_after_a_failed_read() {
        long[] time = {0L};
        Executor direct = Runnable::run;
        SoundStreamFixture stream = new SoundStreamFixture(SAMPLE_RATE, CHUNK_FRAMES * 10, 2);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            StreamingSound sound = mixer.createStreamingSound(mixer.getMasterBus(), stream, direct);

            sound.start();

            Assertions.assertTrue(sound.isFailed());

            advance(mixer, time, StreamingSound.CHUNK_MILLIS + 1);

            Assertions.assertTrue(sound.isClosed(), "the part read before the failure played");
            Assertions.assertTrue(stream.isClosed());
        }
    }
}

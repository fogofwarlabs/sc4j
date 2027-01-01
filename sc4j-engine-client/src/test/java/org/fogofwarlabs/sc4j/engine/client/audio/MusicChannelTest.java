package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that a music channel plays streamed tracks to their end or repeating, replaces them by buffered ones and back, and closes their
 * streams.
 */
final class MusicChannelTest {
    private static final int SAMPLE_RATE = 1000;
    /**
     * The sample frames of one decoded part at the test sample rate.
     */
    private static final int CHUNK_FRAMES = (int) StreamingSound.CHUNK_MILLIS;
    private static final int TRACK_FRAMES = CHUNK_FRAMES * 2 + CHUNK_FRAMES / 2;
    private static final long FRAME_MILLIS = 10;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private static void advance(@NotNull AudioMixer mixer, long @NotNull [] time, long millis) {
        for (long passed = 0; passed < millis; passed += FRAME_MILLIS) {
            time[0] += FRAME_MILLIS * NANOS_PER_MILLI;

            mixer.update(time[0] / NANOS_PER_MILLI);
        }
    }

    @Test
    void streamed_track_plays_until_its_last_part_played() {
        long[] time = {0L};
        SoundStreamFixture track = new SoundStreamFixture(SAMPLE_RATE, TRACK_FRAMES, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            MusicChannel channel = mixer.createMusicChannel(mixer.createBus(), Runnable::run);

            channel.play(track, false);

            Assertions.assertTrue(channel.isPlaying());

            advance(mixer, time, TRACK_FRAMES - FRAME_MILLIS);

            Assertions.assertTrue(channel.isPlaying(), "the last part still plays");

            advance(mixer, time, 2 * FRAME_MILLIS);

            Assertions.assertFalse(channel.isPlaying());
            Assertions.assertTrue(track.isClosed());
        }
    }

    @Test
    void repeating_streamed_track_starts_again_until_the_channel_stops() {
        long[] time = {0L};
        SoundStreamFixture track = new SoundStreamFixture(SAMPLE_RATE, TRACK_FRAMES, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            MusicChannel channel = mixer.createMusicChannel(mixer.createBus(), Runnable::run);

            channel.play(track, true);
            advance(mixer, time, 3 * TRACK_FRAMES);

            Assertions.assertTrue(channel.isPlaying());
            Assertions.assertTrue(track.getRewindCount() >= 2);
            Assertions.assertFalse(track.isClosed());

            channel.stop();

            Assertions.assertFalse(channel.isPlaying());
            Assertions.assertTrue(track.isClosed());
        }
    }

    @Test
    void streamed_track_ends_after_a_failed_read() {
        long[] time = {0L};
        SoundStreamFixture track = new SoundStreamFixture(SAMPLE_RATE, TRACK_FRAMES, 2);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            MusicChannel channel = mixer.createMusicChannel(mixer.createBus(), Runnable::run);

            channel.play(track, true);
            advance(mixer, time, CHUNK_FRAMES + 2 * FRAME_MILLIS);

            Assertions.assertFalse(channel.isPlaying());
            Assertions.assertTrue(track.isClosed());
        }
    }

    @Test
    void streamed_and_buffered_tracks_replace_each_other() {
        long[] time = {0L};
        SoundStreamFixture first = new SoundStreamFixture(SAMPLE_RATE, TRACK_FRAMES, 0);
        SoundStreamFixture second = new SoundStreamFixture(SAMPLE_RATE, TRACK_FRAMES, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            MusicChannel channel = mixer.createMusicChannel(mixer.createBus(), Runnable::run);

            channel.play(first, true);
            channel.play(mixer.createBuffer(new SoundClip(SAMPLE_RATE, 1, new short[TRACK_FRAMES])), false);

            Assertions.assertTrue(first.isClosed(), "the replaced stream is closed");
            Assertions.assertTrue(channel.isPlaying());

            channel.play(second, false);

            Assertions.assertTrue(channel.isPlaying());

            channel.close();

            Assertions.assertTrue(second.isClosed());
            Assertions.assertFalse(channel.isPlaying());
        }
    }

    @Test
    void play_should_close_a_stream_that_the_closed_channel_refuses() {
        SoundStreamFixture track = new SoundStreamFixture(SAMPLE_RATE, TRACK_FRAMES, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L))) {
            MusicChannel channel = mixer.createMusicChannel(mixer.createBus(), Runnable::run);

            channel.close();

            Assertions.assertThrows(IllegalStateException.class, () -> channel.play(track, false));
            Assertions.assertTrue(track.isClosed());
        }
    }
}

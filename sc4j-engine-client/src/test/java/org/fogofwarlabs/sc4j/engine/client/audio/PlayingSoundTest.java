package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests a sound playing on sound channels of a silent device: the time it still plays counts down on the device clock to {@code 0} at its end and
 * is {@code 0} once it is stopped or replaced, and a cancel stops it while at least the minimum is left and lets a shorter rest finish.
 */
final class PlayingSoundTest {
    private static final int SAMPLE_RATE = 1000;
    private static final int FRAMES = 1000;
    private static final long SECOND = 1_000_000_000L;
    private static final long HEARD_NANOS = 300_000_000L;
    private static final int CHANNELS = 2;

    private static @NotNull PlayingSound play(@NotNull SoundChannels channels, @NotNull AudioBuffer buffer) {
        PlayingSound sound = channels.play(SoundCue.of(0), buffer, false, 1.0f, 0.0f);

        Assertions.assertNotNull(sound, "a channel takes the sound");

        return sound;
    }

    @Test
    void get_remaining_nanos_should_count_down_to_the_end_and_be_zero_once_stopped_or_replaced() {
        long[] time = {0L};

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            SoundChannels channels = mixer.createChannels(mixer.getMasterBus(), 1, new OldestChannelPolicy());
            AudioBuffer buffer = mixer.createBuffer(new SoundClip(SAMPLE_RATE, 1, new short[FRAMES]));
            PlayingSound first = play(channels, buffer);

            Assertions.assertEquals(SECOND, first.getRemainingNanos(), "the whole buffer at the start");

            time[0] = HEARD_NANOS;

            Assertions.assertEquals(SECOND - HEARD_NANOS, first.getRemainingNanos());

            PlayingSound second = play(channels, buffer);

            Assertions.assertEquals(0L, first.getRemainingNanos(), "a replaced sound plays no more");
            Assertions.assertEquals(SECOND, second.getRemainingNanos(), "a sound counts from its own start");

            second.stop();

            Assertions.assertEquals(0L, second.getRemainingNanos(), "a stopped sound plays no more");

            PlayingSound third = play(channels, buffer);

            time[0] += SECOND;

            Assertions.assertEquals(0L, third.getRemainingNanos(), "an ended sound plays no more");
            Assertions.assertFalse(third.isPlaying());
        }
    }

    @Test
    void cancel_should_stop_a_sound_with_enough_left_and_let_a_shorter_rest_finish() {
        long[] time = {0L};

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            SoundChannels channels = mixer.createChannels(mixer.getMasterBus(), CHANNELS, new OldestChannelPolicy());
            AudioBuffer buffer = mixer.createBuffer(new SoundClip(SAMPLE_RATE, 1, new short[FRAMES]));
            PlayingSound stopped = play(channels, buffer);

            time[0] = SECOND - SoundPlayback.MINIMUM_STOPPED_REMAINDER_NANOS;
            stopped.cancel();

            Assertions.assertFalse(stopped.isPlaying(), "the minimum left stops the sound");

            PlayingSound finished = play(channels, buffer);

            time[0] += SECOND - SoundPlayback.MINIMUM_STOPPED_REMAINDER_NANOS + 1;
            finished.cancel();

            Assertions.assertTrue(finished.isPlaying(), "a shorter rest finishes");
            Assertions.assertEquals(SoundPlayback.MINIMUM_STOPPED_REMAINDER_NANOS - 1, finished.getRemainingNanos());

            time[0] += SoundPlayback.MINIMUM_STOPPED_REMAINDER_NANOS;

            Assertions.assertFalse(finished.isPlaying(), "the rest ends with the buffer");
        }
    }
}

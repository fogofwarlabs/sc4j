package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks the music player's bus gain from volume, ducking and fades, its followed volume and its playback state.
 */
final class MusicPlayerTest {
    private static final float DELTA = 1e-4f;
    private static final int SAMPLE_RATE = 22_050;
    private static final int FRAMES = 22_050;
    private static final float VOLUME = 0.8f;
    private static final float CHANGED_VOLUME = 0.5f;
    private static final long FADE_PERIOD = MusicPlayer.DEFAULT_FADE_PERIOD_MILLIS;
    private static final long START = 1000;

    /**
     * Records whether it was released and holds no samples.
     */
    private static final class TestBuffer implements AudioBuffer {
        private boolean released;

        private TestBuffer() {
            this.released = false;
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
         * @return the number of sample frames
         */
        @Override
        public int getFrameCount() {
            return FRAMES;
        }

        /**
         * Records the release.
         */
        @Override
        public void release() {
            this.released = true;
        }
    }

    /**
     * Gives a volume the test sets.
     */
    private static final class TestVolume implements VolumeSource {
        private final @NotNull List<@NotNull Listener> listeners;

        private float gain;

        private TestVolume(float gain) {
            this.listeners = new ArrayList<>();

            this.gain = gain;
        }

        /**
         * @return the gain of the volume from {@code 0} (silent) to {@code 1} (full)
         */
        @Override
        public float getGain() {
            return this.gain;
        }

        private void setGain(float gain) {
            this.gain = gain;

            for (Listener listener : List.copyOf(this.listeners)) {
                listener.onGainChanged(this);
            }
        }


        /**
         * Adds a listener of the gain's changes, called after the listeners added before it.
         *
         * @param listener the listener
         */
        @Override
        public void addListener(@NotNull Listener listener) {
            this.listeners.add(listener);
        }

        /**
         * Removes a listener of the gain's changes.
         *
         * @param listener the listener
         */
        @Override
        public void removeListener(@NotNull Listener listener) {
            this.listeners.remove(listener);
        }
    }

    @Test
    void gain_combines_volume_ducking_and_fade_in() {
        long[] time = {0};

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            AudioBus bus = mixer.createBus();
            MusicPlayer player = new MusicPlayer(mixer.createMusicChannel(bus, Runnable::run), bus);

            player.setVolume(VOLUME, true);

            Assertions.assertEquals(VOLUME, bus.getGain(), DELTA);

            player.setDucked(true);

            Assertions.assertEquals(VOLUME * MusicPlayer.DEFAULT_DUCKED_LEVEL, bus.getGain(), DELTA);

            player.clearDucking();
            player.startFadeIn();

            Assertions.assertEquals(0, bus.getGain(), DELTA);

            player.update(START);
            player.update(START + 2 * FADE_PERIOD);

            Assertions.assertEquals(VOLUME * 2 * MusicPlayer.DEFAULT_FADE_IN_STEP, bus.getGain(), DELTA);

            player.update(START + 100 * FADE_PERIOD);

            Assertions.assertEquals(VOLUME, bus.getGain(), DELTA);

            player.close();
        }
    }

    @Test
    void a_followed_volume_sets_the_gain_with_the_ducking_and_the_fades_and_a_silent_one_stops_the_track() {
        long[] time = {0};
        TestVolume volume = new TestVolume(VOLUME);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            AudioBus bus = mixer.createBus();
            MusicPlayer player = new MusicPlayer(mixer.createMusicChannel(bus, Runnable::run), bus);

            player.setVolumeSource(volume);
            player.setDucked(true);

            Assertions.assertSame(volume, player.findVolumeSource());
            Assertions.assertEquals(VOLUME * MusicPlayer.DEFAULT_DUCKED_LEVEL, bus.getGain(), DELTA, "the ducking multiplies the volume");

            volume.setGain(CHANGED_VOLUME);

            Assertions.assertEquals(CHANGED_VOLUME * MusicPlayer.DEFAULT_DUCKED_LEVEL, bus.getGain(), DELTA, "the player follows the volume");

            player.clearDucking();
            player.startFadeIn();
            player.update(START);
            player.update(START + 2 * FADE_PERIOD);

            Assertions.assertEquals(CHANGED_VOLUME * 2 * MusicPlayer.DEFAULT_FADE_IN_STEP, bus.getGain(), DELTA, "the fade multiplies the volume");

            player.play(mixer.createBuffer(new SoundClip(SAMPLE_RATE, 1, new short[FRAMES])), true);
            volume.setGain(0);

            Assertions.assertEquals(0, bus.getGain(), DELTA);
            Assertions.assertFalse(player.isActive(), "a silent volume stops the track");

            player.setVolumeSource(null);
            volume.setGain(VOLUME);

            Assertions.assertNull(player.findVolumeSource());
            Assertions.assertEquals(0, bus.getGain(), DELTA, "a player that follows no volume keeps its last one");

            player.setVolumeSource(volume);
            player.close();

            Assertions.assertTrue(volume.listeners.isEmpty(), "the closed player follows no volume");
        }
    }

    @Test
    void play_and_stop_should_track_the_active_state() {
        long[] time = {0};

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            AudioBus bus = mixer.createBus();
            MusicPlayer player = new MusicPlayer(mixer.createMusicChannel(bus, Runnable::run), bus);

            player.play(mixer.createBuffer(new SoundClip(SAMPLE_RATE, 1, new short[FRAMES])), true);

            Assertions.assertTrue(player.isActive());
            Assertions.assertTrue(player.isPlaying());

            player.stop();

            Assertions.assertFalse(player.isActive());
            Assertions.assertFalse(player.isPlaying());

            player.close();
        }
    }

    @Test
    void play_should_stream_a_track_under_the_volume_and_the_fades() {
        long[] time = {0};
        SoundStreamFixture track = new SoundStreamFixture(SAMPLE_RATE, FRAMES, 0);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            AudioBus bus = mixer.createBus();
            MusicPlayer player = new MusicPlayer(mixer.createMusicChannel(bus, Runnable::run), bus);

            player.setVolume(VOLUME, true);
            player.play(track, true);
            player.setDucked(true);

            Assertions.assertTrue(player.isActive());
            Assertions.assertTrue(player.isPlaying());
            Assertions.assertEquals(VOLUME * MusicPlayer.DEFAULT_DUCKED_LEVEL, bus.getGain(), DELTA);

            player.fadeOut();
            player.update(START);
            player.update(START + 100 * FADE_PERIOD);

            Assertions.assertFalse(player.isActive(), "the silent track stops");
            Assertions.assertFalse(player.isPlaying());
            Assertions.assertTrue(track.isClosed());
        }
    }

    @Test
    void player_without_a_channel_releases_the_buffer_of_a_track() {
        TestBuffer track = new TestBuffer();
        MusicPlayer player = new MusicPlayer(null, null);

        player.play(track, false);

        Assertions.assertFalse(player.isActive());
        Assertions.assertTrue(track.released);
    }

    @Test
    void player_without_a_channel_closes_the_stream_of_a_track() {
        SoundStreamFixture track = new SoundStreamFixture(SAMPLE_RATE, FRAMES, 0);
        MusicPlayer player = new MusicPlayer(null, null);

        player.play(track, false);

        Assertions.assertFalse(player.isActive());
        Assertions.assertTrue(track.isClosed());
    }

    @Test
    void player_without_a_channel_keeps_state_and_plays_nothing() {
        MusicPlayer player = new MusicPlayer(null, null);

        player.setVolume(VOLUME, true);
        player.fadeOut();

        Assertions.assertFalse(player.hasChannel());
        Assertions.assertFalse(player.isActive());
        Assertions.assertFalse(player.isPlaying());
        Assertions.assertEquals(VOLUME, player.getVolume(), DELTA);
    }
}

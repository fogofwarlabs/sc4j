package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks the mixer's bus gains, channel policies, owned buffers, music channels, streams and closing on a silent device.
 */
final class AudioMixerTest {
    private static final int SAMPLE_RATE = 1000;
    private static final int FRAMES = 1000;
    private static final long SECOND = 1_000_000_000L;
    private static final float DELTA = 1e-6f;
    private static final int LOW = 1;
    private static final int HIGH = 5;

    /**
     * A silent device that keeps the voices it created and the buffers it released.
     */
    private static final class RecordingDevice implements AudioDevice {
        private final @NotNull SilentAudioDevice device;
        private final @NotNull List<RecordingVoice> voices;
        private final @NotNull List<RecordingStreamVoice> streamVoices;

        private int releasedBuffers;

        private RecordingDevice(long @NotNull [] time) {
            this.device       = new SilentAudioDevice(() -> time[0]);
            this.voices       = new ArrayList<>();
            this.streamVoices = new ArrayList<>();

            this.releasedBuffers = 0;
        }

        /**
         * @return the monotonic playback time in nanoseconds, on which voices finish their buffers
         */
        @Override
        public long getTime() {
            return this.device.getTime();
        }

        /**
         * Uploads a clip into a new buffer.
         *
         * @param clip the samples
         * @return the created buffer, which the caller releases
         * @throws IllegalArgumentException if the device cannot play the clip's channel count
         * @throws IllegalStateException    if the device is closed or the upload fails
         */
        @Override
        public @NotNull AudioBuffer createBuffer(@NotNull SoundClip clip) {
            return new RecordingBuffer(this, this.device.createBuffer(clip));
        }

        /**
         * Creates a stopped voice without a buffer, at gain {@code 1} and centered.
         *
         * @return the created voice, which the caller releases
         * @throws IllegalStateException if the device is closed or cannot create a voice
         */
        @Override
        public @NotNull AudioVoice createVoice() {
            RecordingVoice voice = new RecordingVoice(this.device.createVoice());

            this.voices.add(voice);

            return voice;
        }

        /**
         * Creates a stopped stream voice without clips, at gain {@code 1} and centered.
         *
         * @return the created voice, which the caller releases
         * @throws IllegalStateException if the device is closed or cannot create a voice
         */
        @Override
        public @NotNull StreamVoice createStreamVoice() {
            RecordingStreamVoice voice = new RecordingStreamVoice(this.device.createStreamVoice());

            this.streamVoices.add(voice);

            return voice;
        }

        /**
         * Closes the device and releases the buffers and voices that were not released. They must not be used again.
         */
        @Override
        public void close() {
            this.device.close();
        }
    }

    /**
     * A silent buffer that counts its release.
     */
    private static final class RecordingBuffer implements AudioBuffer {
        private final @NotNull RecordingDevice owner;
        private final @NotNull AudioBuffer buffer;

        private RecordingBuffer(@NotNull RecordingDevice owner, @NotNull AudioBuffer buffer) {
            this.owner  = owner;
            this.buffer = buffer;
        }

        /**
         * @return the number of sample frames per second
         */
        @Override
        public int getSampleRate() {
            return this.buffer.getSampleRate();
        }

        /**
         * @return the number of channels
         */
        @Override
        public int getChannelCount() {
            return this.buffer.getChannelCount();
        }

        /**
         * @return the number of sample frames
         */
        @Override
        public int getFrameCount() {
            return this.buffer.getFrameCount();
        }

        /**
         * Releases the samples. No voice may hold the buffer when it is released, and a released buffer must not be used again. Never throws.
         */
        @Override
        public void release() {
            this.owner.releasedBuffers++;
            this.buffer.release();
        }
    }

    /**
     * A silent voice that keeps its gain, position and release.
     */
    private static final class RecordingVoice implements AudioVoice {
        private final @NotNull AudioVoice voice;

        private float gain;
        private float pan;
        private boolean released;

        private RecordingVoice(@NotNull AudioVoice voice) {
            this.voice = voice;

            this.gain     = 1.0f;
            this.pan      = 0.0f;
            this.released = false;
        }

        /**
         * @return {@code true} if the voice is playing, {@code false} if it is stopped or its samples ended
         */
        @Override
        public boolean isPlaying() {
            return this.voice.isPlaying();
        }

        /**
         * Sets the buffer the voice plays; the voice must be stopped.
         *
         * @param buffer the buffer, or {@code null} to detach the current one
         */
        @Override
        public void setBuffer(@Nullable AudioBuffer buffer) {
            this.voice.setBuffer(buffer == null ? null : ((RecordingBuffer) buffer).buffer);
        }

        /**
         * Sets whether the voice repeats its buffer.
         *
         * @param looping whether the buffer repeats
         */
        @Override
        public void setLooping(boolean looping) {
            this.voice.setLooping(looping);
        }

        /**
         * Sets the gain the voice plays at.
         *
         * @param gain the linear gain, {@code 1} unattenuated
         */
        @Override
        public void setGain(float gain) {
            this.gain = gain;
        }

        /**
         * Sets the stereo position of a mono buffer; stereo buffers keep their own channels.
         *
         * @param pan the position from {@code -1} (left) through {@code 0} (center) to {@code 1} (right)
         */
        @Override
        public void setPan(float pan) {
            this.pan = pan;
        }

        /**
         * Starts playing the buffer from its first sample.
         */
        @Override
        public void start() {
            this.voice.start();
        }

        /**
         * Stops playing.
         */
        @Override
        public void stop() {
            this.voice.stop();
        }

        /**
         * Releases the voice; it must be stopped. A released voice must not be used again. Never throws.
         */
        @Override
        public void release() {
            this.released = true;
            this.voice.release();
        }
    }

    /**
     * A silent stream voice that keeps its gain.
     */
    private static final class RecordingStreamVoice implements StreamVoice {
        private final @NotNull StreamVoice voice;

        private float gain;

        private RecordingStreamVoice(@NotNull StreamVoice voice) {
            this.voice = voice;

            this.gain = 1.0f;
        }

        /**
         * @return {@code true} if the voice is playing, {@code false} if it is stopped or its queued clips ended
         */
        @Override
        public boolean isPlaying() {
            return this.voice.isPlaying();
        }

        /**
         * @return the number of queued clips that have not finished playing
         */
        @Override
        public int getPendingClipCount() {
            return this.voice.getPendingClipCount();
        }

        /**
         * Sets the gain the voice plays at.
         *
         * @param gain the linear gain, {@code 1} unattenuated
         */
        @Override
        public void setGain(float gain) {
            this.gain = gain;
        }

        /**
         * Sets the stereo position of mono clips; stereo clips keep their own channels.
         *
         * @param pan the position from {@code -1} (left) through {@code 0} (center) to {@code 1} (right)
         */
        @Override
        public void setPan(float pan) {
            this.voice.setPan(pan);
        }

        /**
         * Appends a clip to the voice's queue; it plays after the clips queued before it. Finished clips are released.
         *
         * @param clip the samples, of the same format as the clips queued before
         * @throws IllegalArgumentException if the device cannot play the clip's channel count
         */
        @Override
        public void queue(@NotNull SoundClip clip) {
            this.voice.queue(clip);
        }

        /**
         * Starts playing the queued clips, or resumes after the queue ran dry.
         */
        @Override
        public void start() {
            this.voice.start();
        }

        /**
         * Stops playing and drops every queued clip.
         */
        @Override
        public void stop() {
            this.voice.stop();
        }

        /**
         * Releases the voice and its clips. A released voice must not be used again. Never throws.
         */
        @Override
        public void release() {
            this.voice.release();
        }
    }

    /**
     * A cue that conflicts with playing cues of the same name.
     */
    private static final class NamedCue implements SoundCue {
        private final @NotNull String name;
        private final int priority;
        private final boolean preemptible;

        private NamedCue(@NotNull String name, int priority, boolean preemptible) {
            this.name        = name;
            this.priority    = priority;
            this.preemptible = preemptible;
        }

        /**
         * @return the priority, higher is more important
         */
        @Override
        public int getPriority() {
            return this.priority;
        }

        /**
         * @return {@code true} if a sound of higher priority may replace this one while it plays, {@code false} otherwise
         */
        @Override
        public boolean isPreemptible() {
            return this.preemptible;
        }

        /**
         * Tells whether a playing sound keeps this sound from starting.
         *
         * @param playing the cue of a playing sound
         * @return {@code true} if this sound must not start while that one plays, {@code false} otherwise
         */
        @Override
        public boolean conflictsWith(@NotNull SoundCue playing) {
            return playing instanceof NamedCue other && other.name.equals(this.name);
        }
    }

    private static @NotNull SoundClip createClip(int frames) {
        return new SoundClip(SAMPLE_RATE, 1, new short[frames]);
    }

    @Test
    void sound_plays_at_its_gain_times_bus_and_master_gains() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            AudioBus effects = mixer.createBus();
            SoundChannels channels = mixer.createChannels(effects, 1, new PriorityChannelPolicy());
            AudioBuffer buffer = mixer.createBuffer(createClip(FRAMES));

            Assertions.assertNotNull(channels.play(SoundCue.of(LOW), buffer, false, 0.5f, -0.25f));

            RecordingVoice voice = device.voices.getFirst();

            Assertions.assertEquals(0.5f, voice.gain, DELTA);
            Assertions.assertEquals(-0.25f, voice.pan, DELTA);

            effects.setGain(0.5f);
            mixer.getMasterBus().setGain(0.5f);

            Assertions.assertEquals(0.125f, voice.gain, DELTA);
            Assertions.assertEquals(0.25f, effects.mix(1.0f), DELTA);
            Assertions.assertEquals(0.5f, mixer.getMasterBus().mix(1.0f), DELTA, "the master bus applies only the master gain");

            effects.setGain(2.0f);

            Assertions.assertEquals(1.0f, effects.getGain(), "a bus gain is clamped");
        }
    }

    @Test
    void child_buses_multiply_the_gains_above_them_and_fade_on_the_mixer_update() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            AudioBus music = mixer.createBus();
            AudioBus voices = music.createChild();
            SoundChannels channels = mixer.createChannels(voices, 1, new PriorityChannelPolicy());

            Assertions.assertNotNull(channels.play(SoundCue.of(LOW), mixer.createBuffer(createClip(FRAMES)), true, 1.0f, 0.0f));
            Assertions.assertSame(music, voices.findParent());
            Assertions.assertSame(mixer.getMasterBus(), music.findParent());
            Assertions.assertTrue(mixer.getMasterBus().isMaster());

            RecordingVoice voice = device.voices.getFirst();

            music.setGain(0.5f);
            voices.setGain(0.5f);

            Assertions.assertEquals(0.25f, voice.gain, DELTA, "a sound plays at the gains of every bus above it");

            music.fadeTo(1.0f, 1000);
            mixer.update(100);

            Assertions.assertTrue(music.isFading());
            Assertions.assertEquals(0.5f, music.getGain(), DELTA, "a fade starts at the first update");

            mixer.update(600);

            Assertions.assertEquals(0.75f, music.getGain(), DELTA);
            Assertions.assertEquals(0.375f, voice.gain, DELTA, "a fade reaches the sounds of the buses under the bus");

            mixer.update(1100);

            Assertions.assertFalse(music.isFading());
            Assertions.assertEquals(0.5f, voice.gain, DELTA);

            music.fadeTo(0.0f, 1000);
            music.setGain(0.25f);
            mixer.update(1200);
            mixer.update(1800);

            Assertions.assertFalse(music.isFading(), "a set gain ends the fade");
            Assertions.assertEquals(0.25f, music.getGain(), DELTA);
        }
    }

    @Test
    void playing_sound_changes_its_gain_pan_looping_and_fade_while_it_holds_its_channel() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            SoundChannels channels = mixer.createChannels(mixer.getMasterBus(), 1, new OldestChannelPolicy());
            AudioBuffer buffer = mixer.createBuffer(createClip(FRAMES));
            PlayingSound sound = channels.play(SoundCue.of(LOW), buffer, false, 0.5f, 0.0f);
            RecordingVoice voice = device.voices.getFirst();

            Assertions.assertNotNull(sound);
            Assertions.assertEquals(0.5f, sound.getGain(), DELTA);

            sound.setGain(0.25f);
            sound.setPan(0.5f);
            sound.setLooping(true);
            time[0] = SECOND * 3;

            Assertions.assertEquals(0.25f, voice.gain, DELTA);
            Assertions.assertEquals(0.5f, voice.pan, DELTA);
            Assertions.assertTrue(sound.isPlaying(), "a looping sound plays past its end");
            Assertions.assertEquals(Long.MAX_VALUE, sound.getRemainingNanos());

            sound.fadeTo(0.75f, 1000);
            mixer.update(0);
            mixer.update(500);

            Assertions.assertTrue(sound.isFading());
            Assertions.assertEquals(0.5f, voice.gain, DELTA);

            PlayingSound next = channels.play(SoundCue.of(LOW), buffer, false, 1.0f, 0.0f);

            Assertions.assertNotNull(next);
            Assertions.assertFalse(sound.isFading(), "a replaced sound ends its fade");
            Assertions.assertEquals(SECOND, next.getRemainingNanos(), "the next sound of the channel plays once");

            mixer.update(1000);
            sound.setGain(0.0f);

            Assertions.assertEquals(1.0f, voice.gain, DELTA, "a replaced sound reaches no voice");

            sound.fadeTo(0.75f, 1000);

            Assertions.assertFalse(sound.isFading(), "a replaced sound takes the target gain without a fade");
            Assertions.assertEquals(0.75f, sound.getGain(), DELTA);
            Assertions.assertEquals(1.0f, voice.gain, DELTA);
        }
    }

    @Test
    void priority_policy_takes_free_channel_then_replaces_lowest_preemptible_sound() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            SoundChannels channels = mixer.createChannels(mixer.createBus(), 2, new PriorityChannelPolicy());
            AudioBuffer buffer = mixer.createBuffer(createClip(FRAMES));

            PlayingSound first = channels.play(new NamedCue("a", LOW, true), buffer, false, 1.0f, 0.0f);
            PlayingSound second = channels.play(new NamedCue("b", LOW, false), buffer, false, 1.0f, 0.0f);

            Assertions.assertNotNull(first);
            Assertions.assertNotNull(second);
            Assertions.assertEquals(1, first.getChannel(), "the highest-numbered free channel");
            Assertions.assertEquals(0, second.getChannel());
            Assertions.assertNull(channels.play(new NamedCue("a", HIGH, true), buffer, false, 1.0f, 0.0f), "a conflicting sound waits");
            Assertions.assertNull(channels.play(new NamedCue("c", LOW, true), buffer, false, 1.0f, 0.0f), "an equal priority replaces nothing");

            PlayingSound third = channels.play(new NamedCue("c", HIGH, true), buffer, false, 1.0f, 0.0f);

            Assertions.assertNotNull(third);
            Assertions.assertEquals(1, third.getChannel(), "only the preemptible sound gives way");
            Assertions.assertFalse(first.isPlaying());
            Assertions.assertTrue(second.isPlaying());

            time[0] = SECOND;

            Assertions.assertFalse(third.isPlaying(), "the sound ended with its samples");
            Assertions.assertEquals(0, device.releasedBuffers, "borrowed buffers stay with the caller");
        }
    }

    @Test
    void oldest_policy_replaces_oldest_sound_and_releases_owned_buffers() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            SoundChannels channels = mixer.createChannels(mixer.createBus(), 2, new OldestChannelPolicy());
            PlayingSound first = channels.play(SoundCue.of(0), mixer.createBuffer(createClip(FRAMES)), true, 1.0f, 0.0f);
            PlayingSound second = channels.play(SoundCue.of(0), mixer.createBuffer(createClip(FRAMES)), true, 1.0f, 0.0f);
            PlayingSound third = channels.play(SoundCue.of(0), mixer.createBuffer(createClip(FRAMES)), true, 1.0f, 0.0f);

            Assertions.assertNotNull(first);
            Assertions.assertNotNull(second);
            Assertions.assertNotNull(third);
            Assertions.assertEquals(0, first.getChannel(), "the first free channel");
            Assertions.assertEquals(0, third.getChannel(), "the oldest sound gives way");
            Assertions.assertEquals(1, device.releasedBuffers);

            first.stop();

            Assertions.assertTrue(third.isPlaying(), "a replaced sound stops nothing");

            second.stop();

            Assertions.assertFalse(second.isPlaying());
            Assertions.assertEquals(2, device.releasedBuffers);
        }

        Assertions.assertEquals(3, device.releasedBuffers, "closing releases the last owned buffer");
        Assertions.assertTrue(device.voices.stream().allMatch(voice -> voice.released));
    }

    @Test
    void music_channel_replaces_and_releases_its_tracks() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            AudioBus music = mixer.createBus();
            MusicChannel channel = mixer.createMusicChannel(music, Runnable::run);

            Assertions.assertFalse(channel.isPlaying());
            Assertions.assertTrue(device.voices.isEmpty(), "the voice comes with the first track");

            channel.play(mixer.createBuffer(createClip(FRAMES)), true);
            time[0] = SECOND * 2;

            Assertions.assertTrue(channel.isPlaying(), "a repeating track plays on");

            music.setGain(0.25f);

            Assertions.assertEquals(0.25f, device.voices.getFirst().gain, DELTA);

            channel.play(mixer.createBuffer(createClip(FRAMES)), false);

            Assertions.assertEquals(1, device.releasedBuffers);

            channel.stop();

            Assertions.assertFalse(channel.isPlaying());
            Assertions.assertEquals(2, device.releasedBuffers);
        }
    }

    @Test
    void music_channel_plays_a_streamed_track_at_its_gain_times_the_bus_gain() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            AudioBus music = mixer.createBus();
            MusicChannel channel = mixer.createMusicChannel(music, Runnable::run);

            channel.setGain(0.5f);
            channel.play(new SoundStreamFixture(SAMPLE_RATE, FRAMES, 0), true);

            RecordingStreamVoice voice = device.streamVoices.getFirst();

            Assertions.assertEquals(0.5f, voice.gain, DELTA);

            music.setGain(0.5f);

            Assertions.assertEquals(0.25f, voice.gain, DELTA);

            channel.setGain(1.0f);

            Assertions.assertEquals(0.5f, voice.gain, DELTA);
        }
    }

    @Test
    void stream_plays_queued_clips_and_drops_played_ones() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);

        try (AudioMixer mixer = new AudioMixer(device)) {
            AudioStream stream = mixer.createStream(mixer.getMasterBus());

            stream.queue(createClip(FRAMES), 1.0f);
            stream.queue(createClip(FRAMES), 0.5f);

            Assertions.assertEquals(2, stream.getPendingClipCount());
            Assertions.assertEquals(0.5f, device.streamVoices.getFirst().gain, DELTA);

            time[0] = SECOND;
            stream.queue(createClip(FRAMES), 0.5f);

            Assertions.assertEquals(2, stream.getPendingClipCount());

            stream.close();

            Assertions.assertEquals(0, stream.getPendingClipCount());
        }
    }

    @Test
    void closed_mixer_closes_its_parts_and_device() {
        long[] time = {0L};
        RecordingDevice device = new RecordingDevice(time);
        AudioMixer mixer = new AudioMixer(device);
        SoundChannels channels = mixer.createChannels(mixer.createBus(), 1, new PriorityChannelPolicy());
        AudioBuffer buffer = mixer.createBuffer(createClip(FRAMES));

        mixer.close();

        Assertions.assertTrue(mixer.isClosed());
        Assertions.assertNull(channels.play(SoundCue.of(LOW), buffer, false, 1.0f, 0.0f));
        Assertions.assertFalse(channels.isPlaying(0));
        Assertions.assertThrows(IllegalStateException.class, () -> mixer.createBuffer(createClip(1)));
        Assertions.assertThrows(IllegalStateException.class, device::createVoice, "the device is closed");
    }
}

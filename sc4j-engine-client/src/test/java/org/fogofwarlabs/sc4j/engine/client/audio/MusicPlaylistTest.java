package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.*;
import org.fogofwarlabs.sc4j.engine.resource.audio.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Checks that the music playlist starts, keeps, advances, repeats, skips and crossfades tracks, stops a list whose tracks all fail to play and
 * sets the music bus volume.
 */
final class MusicPlaylistTest {
    private static final int SAMPLE_RATE = 1000;
    /**
     * The length of every test track in sample frames.
     */
    private static final int TRACK_FRAMES = 100;
    private static final int WAVE_HEADER_BYTES = 44;
    private static final int CHUNK_HEADER_BYTES = 8;
    private static final int FORMAT_CHUNK_BYTES = 16;
    private static final short PCM_FORMAT = 1;
    private static final short MONO = 1;
    private static final long TRACK_NANOSECONDS = 100_000_000L;
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;
    private static final long FADE = MusicPlaylist.DEFAULT_FADE_MILLISECONDS;
    private static final float DELTA = 1e-4f;
    private static final float QUARTER = 0.25f;
    private static final float HALF = 0.5f;
    private static final @NotNull ResourceKey FIRST = ResourceKey.of("music-first");
    private static final @NotNull ResourceKey SECOND = ResourceKey.of("music-second");
    private static final @NotNull ResourceKey MISSING = ResourceKey.of("music-missing");
    /**
     * Runs the decoding on the calling thread.
     */
    private static final @NotNull Executor DIRECT = Runnable::run;

    /**
     * Offers mono 16-bit WAV sounds of a fixed length under their keys and records each load; everything else is missing.
     */
    private static final class TrackProvider implements ResourceProvider {
        private final @NotNull Map<@NotNull ResourceKey, @NotNull EncodedSound> sounds;
        private final @NotNull List<@NotNull ResourceKey> loads;

        private TrackProvider(@NotNull ResourceKey @NotNull ... keys) throws IOException {
            this.sounds = new HashMap<>();
            this.loads  = new ArrayList<>();

            for (ResourceKey key : keys) {
                this.sounds.put(key, EncodedSound.of(createWave()));
            }
        }

        private static byte @NotNull [] createWave() {
            int dataBytes = TRACK_FRAMES * Short.BYTES;
            ByteBuffer wave = ByteBuffer.allocate(WAVE_HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN);

            wave.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(WAVE_HEADER_BYTES - CHUNK_HEADER_BYTES + dataBytes);
            wave.put("WAVE".getBytes(StandardCharsets.US_ASCII));
            wave.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(FORMAT_CHUNK_BYTES).putShort(PCM_FORMAT).putShort(MONO);
            wave.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * Short.BYTES).putShort((short) Short.BYTES).putShort((short) Short.SIZE);
            wave.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);

            return wave.array();
        }

        /**
         * Loads a resource.
         *
         * @param <T>  the model type
         * @param type the resource type
         * @param key  the key of the resource
         * @return the resource
         * @throws ResourceNotFoundException if the provider has no resource of the type under the key, or does not offer the type
         */
        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            EncodedSound sound = type == ResourceTypes.SOUND ? this.sounds.get(key) : null;

            this.loads.add(key);

            if (sound == null) {
                throw ResourceNotFoundException.create(type, key);
            }

            return type.cast(sound);
        }
    }

    /**
     * Repeats the track that ended instead of going on with the next one.
     */
    private static final class RepeatingPlaylist extends MusicPlaylist {
        private RepeatingPlaylist(@NotNull AudioMixer mixer) {
            super(mixer, SoundCodecs.WAVE, DIRECT);
        }

        /**
         * Chooses the track that plays after a track of the list ended.
         *
         * @param trackIndex the index of the track that ended
         * @return the same index
         */
        @Override
        protected int selectNextTrack(int trackIndex) {
            return trackIndex;
        }
    }

    /**
     * Opens WAV sounds as streams that fail on their first read, or that end without samples.
     */
    private static final class BrokenCodec implements SoundCodec {
        private final boolean fails;

        private BrokenCodec(boolean fails) {
            this.fails = fails;
        }

        /**
         * @return the encoding of the files the codec decodes
         */
        @Override
        public @NotNull SoundEncoding getEncoding() {
            return SoundEncoding.WAVE;
        }


        /**
         * Opens a stream of the samples of a sound.
         *
         * @param sound the sound, of the codec's encoding
         * @return the opened stream, which the caller closes
         */
        @Override
        public @NotNull SoundStream open(@NotNull EncodedSound sound) {
            boolean failing = this.fails;

            return new SoundStream() {
                @Override
                public int getSampleRate() {
                    return sound.getSampleRate();
                }

                @Override
                public int getChannelCount() {
                    return sound.getChannelCount();
                }

                @Override
                public int getFrameCount() {
                    return sound.getFrameCount();
                }

                @Override
                public int read(short @NotNull [] samples, int frameCount) throws IOException {
                    if (failing) {
                        throw new IOException("broken track");
                    }

                    return 0;
                }

                @Override
                public void rewind() {
                }

                @Override
                public void close() {
                }
            };
        }
    }

    private static void endTrack(@NotNull AudioMixer mixer, @NotNull MusicPlaylist music, long @NotNull [] time) {
        time[0] += TRACK_NANOSECONDS + 1;

        mixer.update(time[0] / NANOSECONDS_PER_MILLISECOND);
        music.update(time[0] / NANOSECONDS_PER_MILLISECOND);
    }

    @Test
    void play_should_fade_in_the_first_track_and_keep_the_list_that_plays() throws IOException {
        TrackProvider tracks = new TrackProvider(FIRST, SECOND);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L));
             MusicPlaylist music = new MusicPlaylist(mixer, SoundCodecs.WAVE, DIRECT)) {
            music.play(tracks, List.of(FIRST, SECOND));

            StreamingSound sound = music.getSound();

            Assertions.assertEquals(FIRST, music.getTrack());
            Assertions.assertNotNull(sound);
            Assertions.assertTrue(sound.isPlaying());
            Assertions.assertEquals(0, sound.getGain(), DELTA, "a new list fades in");

            mixer.update(1);
            mixer.update(1 + FADE / 2);

            Assertions.assertEquals(HALF, sound.getGain(), DELTA);

            mixer.update(1 + FADE);
            music.play(tracks, List.of(FIRST, SECOND));

            Assertions.assertEquals(List.of(FIRST), tracks.loads, "the list that plays is not started again");
            Assertions.assertEquals(1, sound.getGain(), DELTA, "the fade-in reached full gain");
            Assertions.assertFalse(sound.isFading());
        }
    }

    @Test
    void music_moves_to_the_next_track_when_one_ends_and_repeats_the_list() throws IOException {
        long[] time = {0};
        TrackProvider tracks = new TrackProvider(FIRST, SECOND);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]));
             MusicPlaylist music = new MusicPlaylist(mixer, SoundCodecs.WAVE, DIRECT)) {
            music.play(tracks, List.of(FIRST, SECOND));
            endTrack(mixer, music, time);

            Assertions.assertEquals(SECOND, music.getTrack());
            Assertions.assertEquals(1, music.getSound().getGain(), DELTA, "the tracks of a list play without a fade");

            endTrack(mixer, music, time);

            Assertions.assertEquals(FIRST, music.getTrack(), "the list repeats");
            Assertions.assertEquals(List.of(FIRST, SECOND, FIRST), tracks.loads);
        }
    }

    @Test
    void select_next_track_should_choose_the_track_after_one_ended() throws IOException {
        long[] time = {0};
        TrackProvider tracks = new TrackProvider(FIRST, SECOND);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]));
             MusicPlaylist music = new RepeatingPlaylist(mixer)) {
            music.play(tracks, List.of(FIRST, SECOND));
            endTrack(mixer, music, time);

            Assertions.assertEquals(FIRST, music.getTrack());
            Assertions.assertEquals(List.of(FIRST, FIRST), tracks.loads);
        }
    }

    @Test
    void a_list_of_one_track_loops_and_a_new_list_crossfades_with_it() throws IOException {
        long[] time = {0};
        TrackProvider tracks = new TrackProvider(FIRST, SECOND);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]));
             MusicPlaylist music = new MusicPlaylist(mixer, SoundCodecs.WAVE, DIRECT)) {
            music.play(tracks, List.of(FIRST));

            StreamingSound first = music.getSound();

            endTrack(mixer, music, time);
            endTrack(mixer, music, time);

            Assertions.assertSame(first, music.getSound(), "a list of one track loops");
            Assertions.assertTrue(first.isPlaying());

            mixer.update(FADE * 2);

            Assertions.assertEquals(1, first.getGain(), DELTA);

            music.play(tracks, List.of(SECOND));

            StreamingSound second = music.getSound();

            mixer.update(FADE * 3);
            mixer.update(FADE * 3 + FADE / 2);

            Assertions.assertEquals(HALF, first.getGain(), DELTA);
            Assertions.assertEquals(HALF, second.getGain(), DELTA);

            mixer.update(FADE * 4);
            music.update(FADE * 4);

            Assertions.assertTrue(first.isClosed(), "the faded-out track is closed");
            Assertions.assertEquals(1, second.getGain(), DELTA);
            Assertions.assertEquals(SECOND, music.getTrack());
        }
    }

    @Test
    void play_of_an_empty_list_fades_the_music_out() throws IOException {
        TrackProvider tracks = new TrackProvider(FIRST);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L));
             MusicPlaylist music = new MusicPlaylist(mixer, SoundCodecs.WAVE, DIRECT)) {
            music.setFadeMilliseconds(FADE / 2);
            music.play(tracks, List.of(FIRST));
            mixer.update(1);
            mixer.update(1 + FADE);

            StreamingSound sound = music.getSound();

            music.play(tracks, List.of());

            Assertions.assertNull(music.getTrack());
            Assertions.assertNull(music.getSound());
            Assertions.assertTrue(sound.isFading());

            mixer.update(FADE * 2);
            mixer.update(FADE * 3);
            music.update(FADE * 3);

            Assertions.assertEquals(0, sound.getGain(), DELTA);
            Assertions.assertTrue(sound.isClosed());
        }
    }

    @Test
    void a_track_that_cannot_be_read_is_skipped_and_a_list_without_playable_track_stops() throws IOException {
        TrackProvider tracks = new TrackProvider(SECOND);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L));
             MusicPlaylist music = new MusicPlaylist(mixer, SoundCodecs.WAVE, DIRECT)) {
            music.play(tracks, List.of(MISSING, SECOND));

            Assertions.assertEquals(SECOND, music.getTrack(), "the missing track is skipped");

            music.play(tracks, List.of(MISSING));

            Assertions.assertNull(music.getTrack(), "a list without playable track stops the music");
            Assertions.assertTrue(music.getTracks().isEmpty());
            Assertions.assertNull(music.getSound());
        }
    }

    @Test
    void a_list_whose_tracks_all_fail_to_play_stops_instead_of_opening_them_again() throws IOException {
        long[] time = {0};
        TrackProvider tracks = new TrackProvider(FIRST, SECOND);

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]));
             MusicPlaylist failing = new MusicPlaylist(mixer, new SoundCodecs(List.of(new BrokenCodec(true))), DIRECT);
             MusicPlaylist empty = new MusicPlaylist(mixer, new SoundCodecs(List.of(new BrokenCodec(false))), DIRECT)) {
            failing.play(tracks, List.of(FIRST, SECOND));

            for (int frame = 0; frame < 4; frame++) {
                endTrack(mixer, failing, time);
            }

            Assertions.assertNull(failing.getTrack(), "a list whose tracks all fail stops");
            Assertions.assertEquals(List.of(FIRST, SECOND), tracks.loads, "each failing track is opened once");

            tracks.loads.clear();
            empty.play(tracks, List.of(FIRST));

            for (int frame = 0; frame < 4; frame++) {
                endTrack(mixer, empty, time);
            }

            Assertions.assertNull(empty.getTrack(), "a looping track without samples stops");
            Assertions.assertEquals(List.of(FIRST), tracks.loads);
        }
    }

    @Test
    void set_volume_should_set_the_music_bus_and_silence_it_at_zero() {
        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L));
             MusicPlaylist music = new MusicPlaylist(mixer, SoundCodecs.WAVE, DIRECT)) {
            music.setVolume(QUARTER);

            Assertions.assertEquals(QUARTER, music.getVolume(), DELTA);
            Assertions.assertEquals(QUARTER, music.getBus().getGain(), DELTA);

            music.setVolume(0);

            Assertions.assertEquals(0, music.getBus().getGain(), DELTA);
        }
    }
}

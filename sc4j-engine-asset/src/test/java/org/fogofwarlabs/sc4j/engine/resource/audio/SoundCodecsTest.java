package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Checks that the sound codecs decode a sound with the first codec of its encoding and refuse an encoding no codec decodes.
 */
final class SoundCodecsTest {
    private static final int SAMPLE_RATE = 8000;
    private static final short LEVEL = 100;
    private static final int FRAMES = 3;
    private static final @NotNull SoundEncoding LEVELS = new LevelEncoding();

    /**
     * The encoding of a mod format whose one-byte files hold their frame count.
     */
    private static final class LevelEncoding extends SoundEncoding {
        private LevelEncoding() {
            super("levels");
        }

        /**
         * Tells from the start of a file whether the file is of this encoding.
         *
         * @param contents the complete file
         * @return {@code true} if the file has one byte, {@code false} otherwise
         */
        @Override
        public boolean accepts(byte @NotNull [] contents) {
            return contents.length == 1;
        }

        /**
         * Reads the sample format and the length of a file of this encoding without decoding its samples.
         *
         * @param contents the complete file
         * @return the read sound
         */
        @Override
        public @NotNull EncodedSound read(byte @NotNull [] contents) {
            return new EncodedSound(this, contents, SAMPLE_RATE, 1, contents[0]);
        }
    }

    /**
     * Reads frames of one constant level, one frame per read.
     */
    private static final class LevelStream implements SoundStream {
        private final @NotNull EncodedSound sound;
        private final short level;

        private int frameIndex;

        private LevelStream(@NotNull EncodedSound sound, short level) {
            this.sound = sound;
            this.level = level;

            this.frameIndex = 0;
        }

        /**
         * @return the number of sample frames per second
         */
        @Override
        public int getSampleRate() {
            return this.sound.getSampleRate();
        }

        /**
         * @return the number of channels
         */
        @Override
        public int getChannelCount() {
            return 1;
        }

        /**
         * @return the number of sample frames the sound declares
         */
        @Override
        public int getFrameCount() {
            return this.sound.getFrameCount();
        }


        /**
         * Reads the next sample frame into the start of an array.
         *
         * @param samples    receives the sample
         * @param frameCount the most sample frames to read
         * @return the number of sample frames read, {@code 0} only at the end of the sound
         */
        @Override
        public int read(short @NotNull [] samples, int frameCount) {
            if (this.frameIndex == this.sound.getFrameCount() || frameCount == 0) {
                return 0;
            }

            samples[0] = this.level;
            this.frameIndex++;

            return 1;
        }

        /**
         * Moves the stream back to the first sample frame.
         */
        @Override
        public void rewind() {
            this.frameIndex = 0;
        }


        /**
         * Closes the stream and releases what it holds. Never throws.
         */
        @Override
        public void close() {
            this.frameIndex = this.sound.getFrameCount();
        }
    }

    /**
     * Decodes levels files into frames of one constant level.
     */
    private static final class LevelCodec implements SoundCodec {
        private final short level;

        private LevelCodec(short level) {
            this.level = level;
        }

        /**
         * @return the levels encoding
         */
        @Override
        public @NotNull SoundEncoding getEncoding() {
            return LEVELS;
        }


        /**
         * Opens a stream of the samples of a sound.
         *
         * @param sound the sound, of the codec's encoding
         * @return the opened stream, which the caller closes
         */
        @Override
        public @NotNull SoundStream open(@NotNull EncodedSound sound) {
            return new LevelStream(sound, this.level);
        }
    }

    @Test
    void decode_should_use_the_first_codec_of_the_encoding_and_read_its_stream_to_the_end() throws IOException {
        SoundCodecs codecs = new SoundCodecs(List.of(new WaveCodec(), new LevelCodec(LEVEL), new LevelCodec((short) 0)));
        SoundClip clip = codecs.decode(LEVELS.read(new byte[]{FRAMES}));

        Assertions.assertEquals(FRAMES, clip.getFrameCount());
        Assertions.assertEquals(SAMPLE_RATE, clip.getSampleRate());

        for (int index = 0; index < FRAMES; index++) {
            Assertions.assertEquals(LEVEL, clip.getSample(index));
        }
    }

    @Test
    void decode_should_refuse_an_encoding_without_codec_and_a_sound_without_samples() {
        Assertions.assertNull(SoundCodecs.WAVE.findCodec(LEVELS));
        Assertions.assertThrows(IOException.class, () -> SoundCodecs.WAVE.decode(LEVELS.read(new byte[]{FRAMES})));

        SoundCodecs codecs = new SoundCodecs(List.of(new LevelCodec(LEVEL)));

        Assertions.assertThrows(IOException.class, () -> codecs.decode(LEVELS.read(new byte[]{0})), "a sound without samples");
    }
}

package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Decodes RIFF WAVE files of mono or stereo 8-bit, 16-bit or 24-bit PCM ({@link SoundEncoding#WAVE}) in plain Java. 8-bit unsigned samples
 * become {@code (sample - 128) << 8}, 24-bit samples keep their upper {@code 16} bits and 16-bit samples are kept. The samples are those of the
 * first {@code data} chunk.
 */
public final class WaveCodec implements SoundCodec {
    /**
     * The unsigned value of silence in 8-bit PCM.
     */
    private static final int EIGHT_BIT_SILENCE = 0x80;

    private static final int PCM24_SAMPLE_BITS = 24;
    private static final int PCM24_MIDDLE_BYTE_OFFSET = 1;
    private static final int PCM24_HIGH_BYTE_OFFSET = 2;

    /**
     * Reads the samples of a WAVE file from a view of the file.
     */
    private static final class WaveStream implements SoundStream {
        private final @NotNull ByteBuffer input;
        private final @NotNull WaveLayout layout;
        private final int sampleBytes;

        private int frameIndex;
        private boolean closed;

        /**
         * Creates a {@link WaveStream} instance at the first sample frame.
         *
         * @param input  the file in little-endian order
         * @param layout the layout of the file
         */
        private WaveStream(@NotNull ByteBuffer input, @NotNull WaveLayout layout) {
            this.input       = input;
            this.layout      = layout;
            this.sampleBytes = layout.getSampleBits() / Byte.SIZE;

            this.frameIndex = 0;
            this.closed     = false;
        }

        /**
         * @return the number of sample frames per second
         */
        @Override
        public int getSampleRate() {
            return this.layout.getSampleRate();
        }

        /**
         * @return the number of channels
         */
        @Override
        public int getChannelCount() {
            return this.layout.getChannels();
        }

        /**
         * @return the number of sample frames the sound declares, {@code -1} if it declares none
         */
        @Override
        public int getFrameCount() {
            return this.layout.getFrameCount();
        }


        /**
         * Reads the next sample frames into the start of an array.
         *
         * @param samples    receives the samples, interleaved by channel
         * @param frameCount the most sample frames to read, at most the array length divided by the channel count
         * @return the number of sample frames read, {@code 0} only at the end of the sound
         * @throws IOException if the samples cannot be decoded or the stream is closed
         */
        @Override
        public int read(short @NotNull [] samples, int frameCount) throws IOException {
            if (this.closed) {
                throw Exceptions.newIOException("The WAVE stream is closed.");
            }

            int frames = Math.min(frameCount, this.layout.getFrameCount() - this.frameIndex);
            int sampleCount = frames * this.layout.getChannels();
            int offset = this.layout.getSampleOffset() + this.frameIndex * this.layout.getChannels() * this.sampleBytes;

            for (int index = 0; index < sampleCount; index++, offset += this.sampleBytes) {
                samples[index] = readSample(this.input, offset, this.layout.getSampleBits());
            }

            this.frameIndex += frames;

            return frames;
        }

        /**
         * Moves the stream back to the first sample frame.
         *
         * @throws IOException if the stream cannot start again or is closed
         */
        @Override
        public void rewind() throws IOException {
            if (this.closed) {
                throw Exceptions.newIOException("The WAVE stream is closed.");
            }

            this.frameIndex = 0;
        }


        /**
         * Closes the stream and releases what it holds. Never throws.
         */
        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Reads one sample as signed {@code 16}-bit PCM.
     *
     * @param input      the file in little-endian order
     * @param offset     the file offset of the sample
     * @param sampleBits the bits of one sample: {@code 8}, {@code 16} or {@code 24}
     * @return the sample
     */
    private static short readSample(@NotNull ByteBuffer input, int offset, int sampleBits) {
        if (sampleBits == Byte.SIZE) {
            return (short) ((Byte.toUnsignedInt(input.get(offset)) - EIGHT_BIT_SILENCE) << Byte.SIZE);
        }

        if (sampleBits == PCM24_SAMPLE_BITS) {
            int high = input.get(offset + PCM24_HIGH_BYTE_OFFSET);
            int middle = Byte.toUnsignedInt(input.get(offset + PCM24_MIDDLE_BYTE_OFFSET));

            return (short) (high << Byte.SIZE | middle);
        }

        return input.getShort(offset);
    }


    /**
     * Creates a {@link WaveCodec} instance.
     */
    public WaveCodec() {
    }

    /**
     * @return {@link SoundEncoding#WAVE}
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
     * @throws IOException if the sound is of another encoding or cannot be decoded
     */
    @Override
    public @NotNull SoundStream open(@NotNull EncodedSound sound) throws IOException {
        ByteBuffer input = sound.getContentBuffer().order(ByteOrder.LITTLE_ENDIAN);

        return new WaveStream(input, WaveLayout.read(input));
    }

    /**
     * Decodes every sample of a sound.
     *
     * @param sound the sound, of the codec's encoding
     * @return the decoded samples
     * @throws IOException if the sound is of another encoding, cannot be decoded or holds no samples
     */
    @Override
    public @NotNull SoundClip decode(@NotNull EncodedSound sound) throws IOException {
        ByteBuffer input = sound.getContentBuffer().order(ByteOrder.LITTLE_ENDIAN);
        WaveLayout layout = WaveLayout.read(input);
        int sampleBytes = layout.getSampleBits() / Byte.SIZE;
        short[] samples = new short[layout.getFrameCount() * layout.getChannels()];

        for (int index = 0, offset = layout.getSampleOffset(); index < samples.length; index++, offset += sampleBytes) {
            samples[index] = readSample(input, offset, layout.getSampleBits());
        }

        return new SoundClip(layout.getSampleRate(), layout.getChannels(), samples);
    }
}

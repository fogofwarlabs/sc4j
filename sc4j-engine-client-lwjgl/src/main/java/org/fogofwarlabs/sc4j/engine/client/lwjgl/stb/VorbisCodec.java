package org.fogofwarlabs.sc4j.engine.client.lwjgl.stb;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodec;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundEncoding;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;

/**
 * Decodes {@link SoundEncoding#OGG_VORBIS} sounds to 16-bit samples with {@code stb_vorbis}. A stream ends at a decoder error or when a frame
 * without samples reads no more input.
 */
public final class VorbisCodec implements SoundCodec {
    private static final int MONO_CHANNELS = 1;
    private static final int STEREO_CHANNELS = 2;
    /**
     * The long block length in maximal frame sizes of {@code stb_vorbis}: one decoded frame holds up to one long block of samples per channel.
     */
    private static final int LONG_BLOCK_FRAME_SIZES = 2;

    /**
     * Reads the samples of one Ogg Vorbis sound held in native memory, one decoded frame at a time.
     */
    private static final class VorbisStream implements SoundStream {
        private final @NotNull ByteBuffer input;
        private final long decoder;
        private final int sampleRate;
        private final int channelCount;
        private final int frameCount;

        private final @NotNull ShortBuffer frame;
        private int frameOffset;
        private int frameSamples;
        private int inputOffset;
        private boolean ended;

        private boolean closed;

        /**
         * Creates a {@link VorbisStream} instance at the first sample frame.
         *
         * @param input        the complete file in native memory, which the stream frees
         * @param decoder      the opened decoder of the file, which the stream closes
         * @param sampleRate   the number of sample frames per second
         * @param channelCount the number of channels, {@code 1} or {@code 2}
         * @param maxFrameSize the largest frame of the decoder in samples per channel
         * @param frameCount   the number of sample frames the sound declares, {@code -1} if unknown
         */
        private VorbisStream(@NotNull ByteBuffer input, long decoder, int sampleRate, int channelCount, int maxFrameSize, int frameCount) {
            this.input        = input;
            this.decoder      = decoder;
            this.sampleRate   = sampleRate;
            this.channelCount = channelCount;
            this.frameCount   = frameCount;

            this.frame        = MemoryUtil.memAllocShort(channelCount * maxFrameSize * LONG_BLOCK_FRAME_SIZES);
            this.frameOffset  = 0;
            this.frameSamples = 0;
            this.inputOffset  = STBVorbis.stb_vorbis_get_file_offset(decoder);
            this.ended        = false;

            this.closed = false;
        }

        /**
         * @return the number of sample frames per second
         */
        @Override
        public int getSampleRate() {
            return this.sampleRate;
        }

        /**
         * @return the number of channels, {@code 1} or {@code 2}
         */
        @Override
        public int getChannelCount() {
            return this.channelCount;
        }

        /**
         * @return the number of sample frames the sound declares, {@code -1} if unknown
         */
        @Override
        public int getFrameCount() {
            return this.frameCount;
        }


        /**
         * Reads the next sample frames into the start of an array, interleaved by channel.
         *
         * @param samples    receives the samples, at least {@code frameCount} times the channel count long
         * @param frameCount the most sample frames to read
         * @return the number of sample frames read, {@code 0} only at the end of the sound
         * @throws IOException if the stream is closed
         */
        @Override
        public int read(short @NotNull [] samples, int frameCount) throws IOException {
            if (this.closed) {
                throw Exceptions.newIOException("Ogg Vorbis stream is closed.");
            }

            int samplesRead = 0;
            int samplesWanted = frameCount * this.channelCount;

            while (samplesRead < samplesWanted) {
                if (this.frameOffset == this.frameSamples) {
                    if (this.ended || !this.decodeFrame()) {
                        break;
                    }
                }

                int copied = Math.min(this.frameSamples - this.frameOffset, samplesWanted - samplesRead);

                this.frame.get(this.frameOffset, samples, samplesRead, copied);
                this.frameOffset += copied;
                samplesRead += copied;
            }

            return samplesRead / this.channelCount;
        }

        /**
         * Moves the stream back to the first sample frame.
         *
         * @throws IOException if the stream is closed or the decoder cannot seek
         */
        @Override
        public void rewind() throws IOException {
            if (this.closed || !STBVorbis.stb_vorbis_seek_start(this.decoder)) {
                throw Exceptions.newIOException("Ogg Vorbis stream cannot rewind.");
            }

            STBVorbis.stb_vorbis_get_error(this.decoder);

            this.frameOffset  = 0;
            this.frameSamples = 0;
            this.inputOffset  = STBVorbis.stb_vorbis_get_file_offset(this.decoder);
            this.ended        = false;
        }

        /**
         * Decodes the next frame with samples.
         *
         * @return {@code true} if a frame with samples was decoded, {@code false} at the end of the sound
         */
        private boolean decodeFrame() {
            while (true) {
                int frameLength = STBVorbis.stb_vorbis_get_frame_short_interleaved(this.decoder, this.channelCount, this.frame);
                int previousInputOffset = this.inputOffset;

                this.inputOffset = STBVorbis.stb_vorbis_get_file_offset(this.decoder);

                if (frameLength > 0) {
                    this.frameOffset  = 0;
                    this.frameSamples = frameLength * this.channelCount;

                    return true;
                }

                if (STBVorbis.stb_vorbis_get_error(this.decoder) != STBVorbis.VORBIS__no_error || this.inputOffset == previousInputOffset) {
                    this.ended = true;

                    return false;
                }
            }
        }


        /**
         * Closes the decoder and frees the native memory. Never throws.
         */
        @Override
        public void close() {
            if (this.closed) {
                return;
            }

            this.closed = true;

            STBVorbis.stb_vorbis_close(this.decoder);
            MemoryUtil.memFree(this.frame);
            MemoryUtil.memFree(this.input);
        }
    }

    /**
     * Creates a {@link VorbisCodec} instance.
     */
    public VorbisCodec() {
    }

    /**
     * @return {@link SoundEncoding#OGG_VORBIS}
     */
    @Override
    public @NotNull SoundEncoding getEncoding() {
        return SoundEncoding.OGG_VORBIS;
    }


    /**
     * Opens a stream of the samples of an Ogg Vorbis sound. The stream holds a copy of the file in native memory until it is closed.
     *
     * @param sound the sound, of the Ogg Vorbis encoding
     * @return the opened stream, which the caller closes
     * @throws IOException if the sound is of another encoding, cannot be opened or has neither {@code 1} nor {@code 2} channels
     */
    @Override
    public @NotNull SoundStream open(@NotNull EncodedSound sound) throws IOException {
        if (sound.getEncoding() != SoundEncoding.OGG_VORBIS) {
            throw Exceptions.newIOException("{0} sound is not Ogg Vorbis.", sound.getEncoding());
        }

        ByteBuffer input = MemoryUtil.memAlloc(sound.getLength());
        long decoder = MemoryUtil.NULL;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            input.put(sound.getContentBuffer()).flip();
            decoder = STBVorbis.stb_vorbis_open_memory(input, stack.mallocInt(1), null);

            if (decoder == MemoryUtil.NULL) {
                throw Exceptions.newIOException("Ogg Vorbis sound cannot be decoded.");
            }

            STBVorbisInfo info = STBVorbis.stb_vorbis_get_info(decoder, STBVorbisInfo.malloc(stack));
            int channels = info.channels();

            if (channels != MONO_CHANNELS && channels != STEREO_CHANNELS) {
                throw Exceptions.newIOException("Ogg Vorbis sound has {0} channels.", channels);
            }

            return new VorbisStream(input, decoder, info.sample_rate(), channels, info.max_frame_size(), sound.getFrameCount());
        } catch (IOException | RuntimeException exception) {
            if (decoder != MemoryUtil.NULL) {
                STBVorbis.stb_vorbis_close(decoder);
            }

            MemoryUtil.memFree(input);

            throw exception;
        }
    }
}

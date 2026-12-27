package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Holds the sample format and the place of the samples of a RIFF WAVE PCM file, of the plain or the extensible format.
 */
final class WaveLayout {
    private static final int RIFF_ID = 0x46464952;
    private static final int WAVE_ID = 0x45564157;
    private static final int FORMAT_CHUNK_ID = 0x20746D66;
    private static final int DATA_CHUNK_ID = 0x61746164;

    private static final int RIFF_HEADER_BYTES = 12;
    private static final int CHUNK_HEADER_BYTES = 8;
    private static final int RIFF_BYTES_OFFSET = 4;
    private static final int WAVE_ID_OFFSET = 8;
    private static final int CHUNK_LENGTH_OFFSET = 4;
    private static final int PCM_FORMAT_BYTES = 16;
    private static final int EXTENSIBLE_FORMAT_BYTES = 40;

    private static final int PCM_FORMAT = 1;
    private static final int EXTENSIBLE_FORMAT = 0xFFFE;
    /**
     * The subformat GUID of PCM samples in the extensible format, as stored in the file.
     */
    private static final byte @NotNull [] PCM_SUBFORMAT = {1, 0, 0, 0, 0, 0, 0x10, 0, (byte) 0x80, 0, 0, (byte) 0xAA, 0, 0x38, (byte) 0x9B, 0x71};
    private static final int MONO_CHANNELS = 1;
    private static final int STEREO_CHANNELS = 2;

    private static final int CHANNELS_OFFSET = 2;
    private static final int SAMPLE_RATE_OFFSET = 4;
    private static final int BLOCK_ALIGNMENT_OFFSET = 12;
    private static final int SAMPLE_BITS_OFFSET = 14;
    private static final int SUBFORMAT_OFFSET = 24;

    private static final int PCM24_SAMPLE_BITS = 24;

    private static final int WORD_ALIGNMENT_MASK = 1;

    /**
     * Creates a {@link WaveLayout} instance of mono or stereo 8-bit, 16-bit or 24-bit PCM in a RIFF WAVE container, of the plain format or of the
     * extensible format with the PCM subformat. The samples are those of the first {@code data} chunk; the {@code fmt } chunk may come before or
     * after it. The byte rate of the {@code fmt } chunk is not read.
     *
     * @param contents the complete file
     * @return the created {@link WaveLayout} instance
     * @throws IOException if the container or sample format is unsupported or malformed
     */
    static @NotNull WaveLayout read(@NotNull ByteBuffer contents) throws IOException {
        ByteBuffer input = contents.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int length = input.limit();

        if (length < RIFF_HEADER_BYTES || input.getInt(0) != RIFF_ID || input.getInt(WAVE_ID_OFFSET) != WAVE_ID) {
            throw Exceptions.newIOException("Sound is not a RIFF WAVE file.");
        }

        long end = Integer.toUnsignedLong(input.getInt(RIFF_BYTES_OFFSET)) + CHUNK_HEADER_BYTES;

        if (end > length || end < RIFF_HEADER_BYTES) {
            throw Exceptions.newIOException("RIFF extent exceeds the sound file.");
        }

        int channels = 0;
        int sampleRate = 0;
        int sampleBits = 0;
        int blockAlignment = 0;
        int sampleOffset = -1;
        int sampleLength = 0;

        for (int offset = RIFF_HEADER_BYTES; offset + (long) CHUNK_HEADER_BYTES <= end; ) {
            int id = input.getInt(offset);
            long chunkLength = Integer.toUnsignedLong(input.getInt(offset + CHUNK_LENGTH_OFFSET));

            if (offset + (long) CHUNK_HEADER_BYTES + chunkLength > end) {
                throw Exceptions.newIOException("WAVE chunk exceeds the RIFF extent.");
            }

            int payload = offset + CHUNK_HEADER_BYTES;

            if (id == FORMAT_CHUNK_ID) {
                if (!isPcm(input, payload, chunkLength)) {
                    throw Exceptions.newIOException("Sound requires unsupported non-PCM WAVE decoding.");
                }

                channels       = Short.toUnsignedInt(input.getShort(payload + CHANNELS_OFFSET));
                sampleRate     = input.getInt(payload + SAMPLE_RATE_OFFSET);
                blockAlignment = Short.toUnsignedInt(input.getShort(payload + BLOCK_ALIGNMENT_OFFSET));
                sampleBits     = Short.toUnsignedInt(input.getShort(payload + SAMPLE_BITS_OFFSET));

                if ((channels != MONO_CHANNELS && channels != STEREO_CHANNELS) ||
                    (sampleBits != Byte.SIZE && sampleBits != Short.SIZE && sampleBits != PCM24_SAMPLE_BITS) ||
                    sampleRate <= 0 || blockAlignment != channels * sampleBits / Byte.SIZE) {
                    throw Exceptions.newIOException("Unsupported or inconsistent PCM sound format.");
                }
            } else if (id == DATA_CHUNK_ID && sampleOffset < 0) {
                sampleOffset = payload;
                sampleLength = (int) chunkLength;

                // Stop at the first data chunk after the format chunk.
                if (channels != 0) {
                    break;
                }
            }

            offset = (int) (payload + chunkLength + (chunkLength & WORD_ALIGNMENT_MASK));
        }

        if (channels == 0 || sampleOffset < 0 || sampleLength == 0 || sampleLength % blockAlignment != 0) {
            throw Exceptions.newIOException("WAVE file has missing or incomplete PCM samples.");
        }

        return new WaveLayout(channels, sampleRate, sampleBits, sampleOffset, sampleLength);
    }

    /**
     * Tells whether a {@code fmt } chunk declares PCM samples: format tag {@code 1}, or the extensible format with the PCM subformat.
     *
     * @param input       the file
     * @param payload     the file offset of the chunk's payload
     * @param chunkLength the length of the payload in bytes
     * @return {@code true} if the samples are PCM, {@code false} otherwise
     */
    private static boolean isPcm(@NotNull ByteBuffer input, int payload, long chunkLength) {
        if (chunkLength < PCM_FORMAT_BYTES) {
            return false;
        }

        int format = Short.toUnsignedInt(input.getShort(payload));

        if (format == PCM_FORMAT) {
            return true;
        }

        if (format != EXTENSIBLE_FORMAT || chunkLength < EXTENSIBLE_FORMAT_BYTES) {
            return false;
        }

        for (int index = 0; index < PCM_SUBFORMAT.length; index++) {
            if (input.get(payload + SUBFORMAT_OFFSET + index) != PCM_SUBFORMAT[index]) {
                return false;
            }
        }

        return true;
    }


    private final int channels;
    private final int sampleRate;
    private final int sampleBits;

    private final int sampleOffset;
    private final int sampleLength;

    /**
     * Creates a {@link WaveLayout} instance.
     *
     * @param channels     the channel count
     * @param sampleRate   the sample frames per second
     * @param sampleBits   the bits of one sample: {@code 8}, {@code 16} or {@code 24}
     * @param sampleOffset the file offset of the first sample
     * @param sampleLength the length of the samples in bytes, a whole number of sample frames
     */
    private WaveLayout(int channels, int sampleRate, int sampleBits, int sampleOffset, int sampleLength) {
        this.channels   = channels;
        this.sampleRate = sampleRate;
        this.sampleBits = sampleBits;

        this.sampleOffset = sampleOffset;
        this.sampleLength = sampleLength;
    }

    /**
     * @return the channel count
     */
    int getChannels() {
        return this.channels;
    }

    /**
     * @return the sample frames per second
     */
    int getSampleRate() {
        return this.sampleRate;
    }

    /**
     * @return the bits of one sample: {@code 8}, {@code 16} or {@code 24}
     */
    int getSampleBits() {
        return this.sampleBits;
    }

    /**
     * @return the file offset of the first sample
     */
    int getSampleOffset() {
        return this.sampleOffset;
    }

    /**
     * @return the number of sample frames
     */
    int getFrameCount() {
        return this.sampleLength / (this.channels * this.sampleBits / Byte.SIZE);
    }
}

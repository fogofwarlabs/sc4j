package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The encoding of Ogg Vorbis files ({@link SoundEncoding#OGG_VORBIS}). It reads the sample format from the Vorbis identification header of the
 * first page and the length from the granule position of the last page of the same stream.
 */
final class OggVorbisEncoding extends SoundEncoding {
    private static final int CAPTURE_PATTERN_BYTES = 4;
    private static final int PAGE_HEADER_BYTES = 27;
    private static final int GRANULE_POSITION_OFFSET = 6;
    private static final int SERIAL_NUMBER_OFFSET = 14;
    private static final int SEGMENT_COUNT_OFFSET = 26;
    private static final int LACING_CONTINUES = 255;

    private static final int IDENTIFICATION_PACKET_TYPE = 1;
    private static final int IDENTIFICATION_HEADER_BYTES = 30;
    private static final int CODEC_NAME_OFFSET = 1;
    private static final int CHANNELS_OFFSET = 11;
    private static final int SAMPLE_RATE_OFFSET = 12;

    private static final byte @NotNull [] CAPTURE_PATTERN = {'O', 'g', 'g', 'S'};
    private static final byte @NotNull [] CODEC_NAME = {'v', 'o', 'r', 'b', 'i', 's'};

    /**
     * Tells whether a capture pattern starts at an offset.
     *
     * @param contents the file
     * @param offset   the offset
     * @return {@code true} if the Ogg page capture pattern starts at the offset, {@code false} otherwise
     */
    private static boolean isPageStart(byte @NotNull [] contents, int offset) {
        for (int index = 0; index < CAPTURE_PATTERN_BYTES; index++) {
            if (contents[offset + index] != CAPTURE_PATTERN[index]) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the granule position of the last page of a stream, the number of sample frames up to the end of that page.
     *
     * @param contents the file
     * @param input    the file in little-endian order
     * @param serial   the serial number of the stream
     * @return the frame count, or {@code -1} if no page of the stream ends a packet or the count exceeds an {@code int}
     */
    private static int findFrameCount(byte @NotNull [] contents, @NotNull ByteBuffer input, int serial) {
        for (int offset = contents.length - PAGE_HEADER_BYTES; offset >= 0; offset--) {
            if (!isPageStart(contents, offset) || input.getInt(offset + SERIAL_NUMBER_OFFSET) != serial) {
                continue;
            }

            long granule = input.getLong(offset + GRANULE_POSITION_OFFSET);

            if (granule >= 0 && granule <= Integer.MAX_VALUE) {
                return (int) granule;
            }

            if (granule != -1) {
                return -1;
            }
        }

        return -1;
    }


    /**
     * Creates an {@link OggVorbisEncoding} instance.
     */
    OggVorbisEncoding() {
        super("Ogg Vorbis");
    }


    /**
     * Tells from the start of a file whether the file is of this encoding.
     *
     * @param contents the complete file
     * @return {@code true} if the file starts with the Ogg page capture pattern {@code OggS}, {@code false} otherwise
     */
    @Override
    public boolean accepts(byte @NotNull [] contents) {
        return contents.length >= CAPTURE_PATTERN_BYTES && isPageStart(contents, 0);
    }

    /**
     * Reads the sample format and the length of a file of this encoding without decoding its samples. The sound keeps the array without a copy;
     * the caller does not change it afterwards.
     *
     * @param contents the complete file
     * @return the read sound
     * @throws IOException if the file does not start with an Ogg page that holds a Vorbis identification header
     */
    @Override
    public @NotNull EncodedSound read(byte @NotNull [] contents) throws IOException {
        if (contents.length < PAGE_HEADER_BYTES || !isPageStart(contents, 0)) {
            throw Exceptions.newIOException("Sound is not an Ogg file.");
        }

        ByteBuffer input = ByteBuffer.wrap(contents).order(ByteOrder.LITTLE_ENDIAN);
        int segments = Byte.toUnsignedInt(contents[SEGMENT_COUNT_OFFSET]);
        int packet = PAGE_HEADER_BYTES + segments;
        int packetLength = 0;

        if (packet > contents.length) {
            throw Exceptions.newIOException("Ogg page exceeds the sound file.");
        }

        for (int index = 0; index < segments; index++) {
            int lacing = Byte.toUnsignedInt(contents[PAGE_HEADER_BYTES + index]);

            packetLength += lacing;

            if (lacing < LACING_CONTINUES) {
                break;
            }
        }

        if (packetLength < IDENTIFICATION_HEADER_BYTES || packet + IDENTIFICATION_HEADER_BYTES > contents.length ||
            contents[packet] != IDENTIFICATION_PACKET_TYPE ||
            !ByteBuffer.wrap(contents, packet + CODEC_NAME_OFFSET, CODEC_NAME.length).equals(ByteBuffer.wrap(CODEC_NAME))) {
            throw Exceptions.newIOException("Ogg sound has no Vorbis identification header.");
        }

        int channels = Byte.toUnsignedInt(contents[packet + CHANNELS_OFFSET]);
        int sampleRate = input.getInt(packet + SAMPLE_RATE_OFFSET);

        if (channels < 1 || sampleRate < 1) {
            throw Exceptions.newIOException("Ogg Vorbis sound has {0} channels at {1} Hz.", channels, sampleRate);
        }

        return new EncodedSound(this, contents, sampleRate, channels, findFrameCount(contents, input, input.getInt(SERIAL_NUMBER_OFFSET)));
    }
}

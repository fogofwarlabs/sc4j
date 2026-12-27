package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Checks that the WAVE codec keeps RIFF WAVE PCM samples, of the plain and the extensible format, reduces 24-bit samples to their upper
 * {@code 16} bits, skips padded unknown chunks, streams the same samples in runs, and that the WAVE encoding rejects malformed files and other
 * formats.
 */
final class WaveCodecTest {
    private static final int RIFF_ID = 0x46464952;
    private static final int WAVE_ID = 0x45564157;
    private static final int FORMAT_CHUNK_ID = 0x20746D66;
    private static final int JUNK_CHUNK_ID = 0x4B4E554A;
    private static final int DATA_CHUNK_ID = 0x61746164;

    private static final int FILE_BYTES = 58;
    private static final int RIFF_BYTES = 50;
    private static final int FORMAT_CHUNK_BYTES = 16;
    private static final int JUNK_CHUNK_BYTES = 1;
    private static final int DATA_CHUNK_BYTES = 4;

    private static final int PCM_FORMAT = 1;
    private static final int CHANNELS = 1;
    private static final int SAMPLE_RATE = 22050;
    private static final int BYTE_RATE = 44100;
    private static final int BLOCK_ALIGNMENT = 2;
    private static final int SAMPLE_BITS = 16;
    private static final int FRAMES = 2;
    private static final short FIRST_SAMPLE = 0x1234;
    private static final short SECOND_SAMPLE = (short) 0xEDCC;

    /**
     * The 24-bit file: its sizes and format, and the samples it is reduced to.
     */
    private static final int TWENTY_FOUR_BIT_FILE_BYTES = 50;
    private static final int TWENTY_FOUR_BIT_RIFF_BYTES = 42;
    private static final int TWENTY_FOUR_BIT_DATA_CHUNK_BYTES = 6;
    private static final int TWENTY_FOUR_BIT_SAMPLE_RATE = 48000;
    private static final int TWENTY_FOUR_BIT_BYTE_RATE = 144000;
    private static final int TWENTY_FOUR_BIT_BLOCK_ALIGNMENT = 3;
    private static final int TWENTY_FOUR_BIT_SAMPLE_BITS = 24;

    /**
     * The extensible file: its sizes and format, a byte rate that does not match the block size, and the subformat GUIDs of PCM and of float
     * samples.
     */
    private static final int EXTENSIBLE_FILE_BYTES = 72;
    private static final int EXTENSIBLE_RIFF_BYTES = 64;
    private static final int EXTENSIBLE_FORMAT_CHUNK_BYTES = 40;
    private static final int EXTENSIBLE_FORMAT = 0xFFFE;
    private static final int EXTENSIBLE_EXTRA_BYTES = 22;
    private static final int FRONT_CENTER_SPEAKER = 4;
    private static final int MISMATCHED_BYTE_RATE = 0;
    private static final int SUBFORMAT_OFFSET = 44;
    private static final byte @NotNull [] PCM_SUBFORMAT = {1, 0, 0, 0, 0, 0, 0x10, 0, (byte) 0x80, 0, 0, (byte) 0xAA, 0, 0x38, (byte) 0x9B, 0x71};
    private static final int FLOAT_SUBFORMAT_TAG = 3;

    /**
     * The unknown chunk's single byte and the pad byte that aligns the next chunk.
     */
    private static final int JUNK_BYTE = 7;
    private static final int PAD_BYTE = 0;

    /**
     * The malformed files: a compressed format tag, a RIFF size past the file end and a data size that splits a sample, written at their offsets.
     */
    private static final int RIFF_BYTES_OFFSET = 4;
    private static final int FORMAT_TAG_OFFSET = 20;
    private static final int DATA_CHUNK_BYTES_OFFSET = 50;
    private static final int COMPRESSED_FORMAT = 2;
    private static final int OVERSIZED_RIFF_BYTES = 255;
    private static final int MISALIGNED_DATA_CHUNK_BYTES = 3;

    /**
     * The bytes after the data chunk of a file whose RIFF size counts them: a chunk header whose size passes the file end, and two bytes.
     */
    private static final int TRAILING_BYTES = 10;
    private static final int TRAILING_CHUNK_BYTES = 0xFFFF0000;
    private static final int RIFF_HEADER_EXCLUDED_BYTES = 8;

    private static byte @NotNull [] createWaveContents() {
        ByteBuffer result = ByteBuffer.allocate(FILE_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        result.putInt(RIFF_ID).putInt(RIFF_BYTES).putInt(WAVE_ID);
        result.putInt(FORMAT_CHUNK_ID).putInt(FORMAT_CHUNK_BYTES).putShort((short) PCM_FORMAT).putShort((short) CHANNELS);
        result.putInt(SAMPLE_RATE).putInt(BYTE_RATE).putShort((short) BLOCK_ALIGNMENT).putShort((short) SAMPLE_BITS);
        result.putInt(JUNK_CHUNK_ID).putInt(JUNK_CHUNK_BYTES).put((byte) JUNK_BYTE).put((byte) PAD_BYTE);
        result.putInt(DATA_CHUNK_ID).putInt(DATA_CHUNK_BYTES).putShort(FIRST_SAMPLE).putShort(SECOND_SAMPLE);

        return result.array();
    }

    private static byte @NotNull [] createExtensibleContents() {
        ByteBuffer result = ByteBuffer.allocate(EXTENSIBLE_FILE_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        result.putInt(RIFF_ID).putInt(EXTENSIBLE_RIFF_BYTES).putInt(WAVE_ID);
        result.putInt(FORMAT_CHUNK_ID).putInt(EXTENSIBLE_FORMAT_CHUNK_BYTES).putShort((short) EXTENSIBLE_FORMAT).putShort((short) CHANNELS);
        result.putInt(SAMPLE_RATE).putInt(MISMATCHED_BYTE_RATE).putShort((short) BLOCK_ALIGNMENT).putShort((short) SAMPLE_BITS);
        result.putShort((short) EXTENSIBLE_EXTRA_BYTES).putShort((short) SAMPLE_BITS).putInt(FRONT_CENTER_SPEAKER).put(PCM_SUBFORMAT);
        result.putInt(DATA_CHUNK_ID).putInt(DATA_CHUNK_BYTES).putShort(FIRST_SAMPLE).putShort(SECOND_SAMPLE);

        return result.array();
    }

    private static @NotNull SoundClip decode(byte @NotNull [] contents) throws IOException {
        return new WaveCodec().decode(SoundEncoding.WAVE.read(contents));
    }

    private static short @NotNull [] getSamples(@NotNull SoundClip clip) {
        short[] samples = new short[clip.getFrameCount() * clip.getChannelCount()];

        clip.copySamples(0, samples, 0, samples.length);

        return samples;
    }


    @Test
    void decode_should_keep_pcm_samples_and_skip_padded_unknown_chunk() throws IOException {
        SoundClip clip = decode(createWaveContents());

        Assertions.assertEquals(CHANNELS, clip.getChannelCount());
        Assertions.assertEquals(SAMPLE_RATE, clip.getSampleRate());
        Assertions.assertArrayEquals(new short[]{FIRST_SAMPLE, SECOND_SAMPLE}, getSamples(clip));
    }

    @Test
    void decode_should_not_read_the_bytes_after_the_data_chunk() throws IOException {
        ByteBuffer file = ByteBuffer.allocate(FILE_BYTES + TRAILING_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        file.put(createWaveContents());
        file.putInt(JUNK_CHUNK_ID).putInt(TRAILING_CHUNK_BYTES).put((byte) JUNK_BYTE).put((byte) JUNK_BYTE);
        file.putInt(RIFF_BYTES_OFFSET, FILE_BYTES + TRAILING_BYTES - RIFF_HEADER_EXCLUDED_BYTES);

        SoundClip clip = decode(file.array());

        Assertions.assertEquals(CHANNELS, clip.getChannelCount());
        Assertions.assertArrayEquals(new short[]{FIRST_SAMPLE, SECOND_SAMPLE}, getSamples(clip));
    }

    @Test
    void decode_should_reduce_twenty_four_bit_samples_to_upper_sixteen_bits() throws IOException {
        ByteBuffer file = ByteBuffer.allocate(TWENTY_FOUR_BIT_FILE_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        file.putInt(RIFF_ID).putInt(TWENTY_FOUR_BIT_RIFF_BYTES).putInt(WAVE_ID);
        file.putInt(FORMAT_CHUNK_ID).putInt(FORMAT_CHUNK_BYTES).putShort((short) PCM_FORMAT).putShort((short) CHANNELS);
        file.putInt(TWENTY_FOUR_BIT_SAMPLE_RATE).putInt(TWENTY_FOUR_BIT_BYTE_RATE).putShort((short) TWENTY_FOUR_BIT_BLOCK_ALIGNMENT)
            .putShort((short) TWENTY_FOUR_BIT_SAMPLE_BITS);
        file.putInt(DATA_CHUNK_ID).putInt(TWENTY_FOUR_BIT_DATA_CHUNK_BYTES);
        file.put(new byte[]{0x11, 0x22, 0x33, (byte) 0xAA, (byte) 0xBB, (byte) 0xCC});

        SoundClip clip = decode(file.array());

        Assertions.assertEquals(CHANNELS, clip.getChannelCount());
        Assertions.assertEquals(TWENTY_FOUR_BIT_SAMPLE_RATE, clip.getSampleRate());
        Assertions.assertArrayEquals(new short[]{0x3322, (short) 0xCCBB}, getSamples(clip));
    }

    @Test
    void open_should_stream_the_samples_in_runs_and_again_after_rewind() throws IOException {
        EncodedSound sound = SoundEncoding.WAVE.read(createWaveContents());
        short[] samples = new short[FRAMES];

        Assertions.assertEquals(FRAMES, sound.getFrameCount());

        try (SoundStream stream = new WaveCodec().open(sound)) {
            Assertions.assertEquals(FRAMES, stream.getFrameCount());
            Assertions.assertEquals(1, stream.read(samples, 1));
            Assertions.assertEquals(FIRST_SAMPLE, samples[0]);
            Assertions.assertEquals(1, stream.read(samples, FRAMES));
            Assertions.assertEquals(SECOND_SAMPLE, samples[0]);
            Assertions.assertEquals(0, stream.read(samples, FRAMES), "the end of the sound reads no frames");

            stream.rewind();

            Assertions.assertEquals(FRAMES, stream.read(samples, FRAMES));
            Assertions.assertArrayEquals(new short[]{FIRST_SAMPLE, SECOND_SAMPLE}, samples);
        }
    }

    @Test
    void read_should_reject_compressed_truncated_and_misaligned_samples() {
        byte[] compressed = createWaveContents();

        compressed[FORMAT_TAG_OFFSET] = COMPRESSED_FORMAT;

        Assertions.assertThrows(IOException.class, () -> SoundEncoding.WAVE.read(compressed));

        byte[] truncated = createWaveContents();

        truncated[RIFF_BYTES_OFFSET] = (byte) OVERSIZED_RIFF_BYTES;

        Assertions.assertThrows(IOException.class, () -> SoundEncoding.WAVE.read(truncated));

        byte[] misaligned = createWaveContents();

        misaligned[DATA_CHUNK_BYTES_OFFSET] = MISALIGNED_DATA_CHUNK_BYTES;

        Assertions.assertThrows(IOException.class, () -> SoundEncoding.WAVE.read(misaligned));
    }

    @Test
    void decode_should_read_extensible_pcm_and_reject_other_subformats() throws IOException {
        SoundClip clip = decode(createExtensibleContents());

        Assertions.assertEquals(CHANNELS, clip.getChannelCount());
        Assertions.assertEquals(SAMPLE_RATE, clip.getSampleRate());
        Assertions.assertArrayEquals(new short[]{FIRST_SAMPLE, SECOND_SAMPLE}, getSamples(clip), "the byte rate is not read");

        byte[] floating = createExtensibleContents();

        floating[SUBFORMAT_OFFSET] = FLOAT_SUBFORMAT_TAG;

        Assertions.assertThrows(IOException.class, () -> SoundEncoding.WAVE.read(floating));
    }

    @Test
    void read_should_reject_an_ogg_vorbis_stream() {
        Assertions.assertThrows(IOException.class, () -> SoundEncoding.WAVE.read(new byte[]{'O', 'g', 'g', 'S', 0, 0, 0, 0}));
    }
}

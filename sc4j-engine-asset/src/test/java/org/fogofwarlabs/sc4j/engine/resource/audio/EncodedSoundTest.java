package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Checks that a sound file is read by its encoding without decoding: the sample format and length of RIFF WAVE and Ogg Vorbis files, the
 * read-only view of the kept file, the equality of sounds of the same file, and the refusal of an Ogg file without a Vorbis stream.
 */
final class EncodedSoundTest {
    private static final int SERIAL = 0x1234;
    private static final int OTHER_SERIAL = 0x5678;
    private static final int CHANNELS = 2;
    private static final int SAMPLE_RATE = 44100;
    private static final long LAST_GRANULE = 12345L;
    private static final long OTHER_STREAM_GRANULE = 99999L;
    private static final long NO_PACKET_ENDS = -1L;

    private static final int PAGE_HEADER_BYTES = 27;
    private static final int OGG_VERSION = 0;
    private static final int FIRST_PAGE = 2;
    private static final int LAST_PAGE = 4;
    private static final int IDENTIFICATION_HEADER_BYTES = 30;
    private static final int IDENTIFICATION_PACKET_TYPE = 1;
    private static final int BLOCK_SIZES = 0xB8;
    private static final int FRAMING_FLAG = 1;

    private static final int WAVE_FILE_BYTES = 52;
    private static final int WAVE_RIFF_BYTES = 44;
    private static final int FORMAT_CHUNK_BYTES = 16;
    private static final int PCM_FORMAT = 1;
    private static final int WAVE_SAMPLE_RATE = 8000;
    private static final int WAVE_FRAMES = 2;
    private static final int WAVE_FRAME_BYTES = 4;

    /**
     * Writes one Ogg page with one packet.
     *
     * @param output   the file
     * @param type     the page type flags
     * @param granule  the granule position of the page
     * @param serial   the serial number of the stream
     * @param sequence the page sequence number
     * @param packet   the packet, below {@code 255} bytes
     */
    private static void putPage(@NotNull ByteBuffer output, int type, long granule, int serial, int sequence, byte @NotNull [] packet) {
        output.put("OggS".getBytes(StandardCharsets.US_ASCII)).put((byte) OGG_VERSION).put((byte) type).putLong(granule).putInt(serial)
              .putInt(sequence).putInt(0).put((byte) 1).put((byte) packet.length).put(packet);
    }

    private static byte @NotNull [] createIdentificationPacket(@NotNull String codec) {
        ByteBuffer packet = ByteBuffer.allocate(IDENTIFICATION_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        packet.put((byte) IDENTIFICATION_PACKET_TYPE).put(codec.getBytes(StandardCharsets.US_ASCII)).putInt(0).put((byte) CHANNELS);
        packet.putInt(SAMPLE_RATE).putInt(0).putInt(0).putInt(0).put((byte) BLOCK_SIZES).put((byte) FRAMING_FLAG);

        return packet.array();
    }

    /**
     * Creates an Ogg file of one stream with an identification page and two later pages, the last of which ends no packet, followed by a page of
     * another stream.
     *
     * @param codec the six-byte codec name of the identification header
     * @return the file
     */
    private static byte @NotNull [] createOggContents(@NotNull String codec) {
        byte[] audio = {0};
        ByteBuffer output = ByteBuffer.allocate((PAGE_HEADER_BYTES + 1) * 4 + IDENTIFICATION_HEADER_BYTES + audio.length * 3)
                                      .order(ByteOrder.LITTLE_ENDIAN);

        putPage(output, FIRST_PAGE, 0L, SERIAL, 0, createIdentificationPacket(codec));
        putPage(output, 0, LAST_GRANULE, SERIAL, 1, audio);
        putPage(output, LAST_PAGE, NO_PACKET_ENDS, SERIAL, 2, audio);
        putPage(output, LAST_PAGE, OTHER_STREAM_GRANULE, OTHER_SERIAL, 0, audio);

        return output.array();
    }

    private static byte @NotNull [] createWaveContents() {
        ByteBuffer output = ByteBuffer.allocate(WAVE_FILE_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        output.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(WAVE_RIFF_BYTES).put("WAVE".getBytes(StandardCharsets.US_ASCII));
        output.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(FORMAT_CHUNK_BYTES).putShort((short) PCM_FORMAT).putShort((short) CHANNELS);
        output.putInt(WAVE_SAMPLE_RATE).putInt(WAVE_SAMPLE_RATE * WAVE_FRAME_BYTES).putShort((short) WAVE_FRAME_BYTES).putShort((short) Short.SIZE);
        output.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(WAVE_FRAMES * WAVE_FRAME_BYTES);

        return output.array();
    }


    @Test
    void of_should_read_the_format_and_length_of_an_ogg_vorbis_file_from_its_stream_pages() throws IOException {
        byte[] contents = createOggContents("vorbis");
        EncodedSound sound = EncodedSound.of(contents);

        Assertions.assertSame(SoundEncoding.OGG_VORBIS, sound.getEncoding());
        Assertions.assertEquals(CHANNELS, sound.getChannelCount());
        Assertions.assertEquals(SAMPLE_RATE, sound.getSampleRate());
        Assertions.assertEquals(LAST_GRANULE, sound.getFrameCount(), "the last page of the stream that ends a packet");
        Assertions.assertEquals(contents.length, sound.getLength());
    }

    @Test
    void of_should_read_the_format_and_length_of_a_riff_wave_file() throws IOException {
        EncodedSound sound = EncodedSound.of(createWaveContents());

        Assertions.assertSame(SoundEncoding.WAVE, sound.getEncoding());
        Assertions.assertEquals(CHANNELS, sound.getChannelCount());
        Assertions.assertEquals(WAVE_SAMPLE_RATE, sound.getSampleRate());
        Assertions.assertEquals(WAVE_FRAMES, sound.getFrameCount());
    }

    @Test
    void of_should_reject_an_ogg_file_without_vorbis_stream_and_other_files() {
        Assertions.assertThrows(IOException.class, () -> EncodedSound.of(createOggContents("opushd")));
        Assertions.assertThrows(IOException.class, () -> EncodedSound.of(new byte[]{1, 2, 3, 4}));
    }

    @Test
    void the_contents_are_kept_and_read_through_a_view_or_a_copy() throws IOException {
        byte[] contents = createWaveContents();
        EncodedSound sound = EncodedSound.of(contents);
        byte[] copy = sound.getContents();

        copy[0] = 0;

        Assertions.assertTrue(sound.getContentBuffer().isReadOnly());
        Assertions.assertEquals(ByteBuffer.wrap(contents), sound.getContentBuffer());
        Assertions.assertTrue(SoundEncoding.WAVE.accepts(sound.getContents()), "a copy leaves the sound as it is");
    }

    @Test
    void sounds_of_the_same_file_should_be_equal() throws IOException {
        EncodedSound sound = EncodedSound.of(createWaveContents());
        EncodedSound same = EncodedSound.of(createWaveContents());
        byte[] changed = createWaveContents();

        changed[changed.length - 1] = 1;

        Assertions.assertEquals(sound, same);
        Assertions.assertEquals(sound.hashCode(), same.hashCode());
        Assertions.assertNotEquals(sound, EncodedSound.of(changed), "other samples");
        Assertions.assertNotEquals(sound, EncodedSound.of(createOggContents("vorbis")), "another file");
    }
}

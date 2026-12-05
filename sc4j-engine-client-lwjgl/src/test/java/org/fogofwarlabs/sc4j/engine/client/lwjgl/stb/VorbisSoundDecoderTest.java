package org.fogofwarlabs.sc4j.engine.client.lwjgl.stb;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.audio.WaveData;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Checks that the Vorbis sound decoder decodes Ogg Vorbis streams up to their end, rejects a stream without audio and hands other files to the
 * RIFF WAVE decoder.
 */
final class VorbisSoundDecoderTest {
    /**
     * The Ogg Vorbis stream cut out of a longer stereo {@code 44100} Hz stream: its pages keep the granule positions of the longer stream, it starts
     * with one long block followed by short blocks, has a run of long blocks after them and ends without an end-of-stream page.
     */
    private static final @NotNull String CUT_STREAM_RESOURCE = "/audio/cut-stream.ogg";
    private static final int CUT_STREAM_CHANNELS = 2;
    private static final int CUT_STREAM_SAMPLE_RATE = 44100;
    private static final int CUT_STREAM_HEADER_PAGES_BYTES = 3927;
    /**
     * The sample frames decoded from the cut stream: the {@code 12224} its packets after the first one add up to, less the {@code 896} at the start
     * that overlap the first long block and are discarded.
     */
    private static final int CUT_STREAM_SAMPLE_FRAMES = 11328;

    private static byte @NotNull [] readCutStream() throws IOException {
        try (InputStream input = VorbisSoundDecoderTest.class.getResourceAsStream(CUT_STREAM_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIOException("Missing test resource {0}", CUT_STREAM_RESOURCE);
            }

            return input.readAllBytes();
        }
    }

    @Test
    void decode_should_decode_a_cut_ogg_vorbis_stream_past_its_frames_without_samples() throws IOException {
        WaveData data = new VorbisSoundDecoder().decode(readCutStream());

        Assertions.assertEquals(CUT_STREAM_CHANNELS, data.getChannels());
        Assertions.assertEquals(CUT_STREAM_SAMPLE_RATE, data.getSampleRate());
        Assertions.assertEquals(Short.SIZE, data.getSampleBits());
        Assertions.assertEquals(CUT_STREAM_SAMPLE_FRAMES * CUT_STREAM_CHANNELS * Short.BYTES, data.getSamples().length);
    }

    @Test
    void decode_should_reject_an_ogg_vorbis_stream_without_audio() throws IOException {
        byte[] headers = Arrays.copyOf(readCutStream(), CUT_STREAM_HEADER_PAGES_BYTES);

        Assertions.assertThrows(IOException.class, () -> new VorbisSoundDecoder().decode(headers));
    }

    @Test
    void decode_should_read_other_files_as_riff_wave() {
        Assertions.assertThrows(IOException.class, () -> new VorbisSoundDecoder().decode(new byte[]{1, 2, 3, 4}));
    }
}

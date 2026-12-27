package org.fogofwarlabs.sc4j.engine.client.lwjgl.stb;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundEncoding;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Checks that the Vorbis codec decodes and streams Ogg Vorbis sounds up to their end, rewinds a stream and rejects a stream without audio.
 */
final class VorbisCodecTest {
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
    /**
     * The sample frames of one read of the streaming check, smaller than a decoded frame of the cut stream.
     */
    private static final int READ_FRAMES = 300;

    private static byte @NotNull [] readCutStream() throws IOException {
        try (InputStream input = VorbisCodecTest.class.getResourceAsStream(CUT_STREAM_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIOException("Missing test resource {0}", CUT_STREAM_RESOURCE);
            }

            return input.readAllBytes();
        }
    }

    private static short @NotNull [] readToEnd(@NotNull SoundStream stream) throws IOException {
        short[] chunk = new short[READ_FRAMES * stream.getChannelCount()];
        short[] samples = new short[0];

        while (true) {
            int frames = stream.read(chunk, READ_FRAMES);

            if (frames == 0) {
                return samples;
            }

            int offset = samples.length;

            samples = Arrays.copyOf(samples, offset + frames * stream.getChannelCount());
            System.arraycopy(chunk, 0, samples, offset, frames * stream.getChannelCount());
        }
    }

    @Test
    void decode_should_decode_a_cut_ogg_vorbis_stream_past_its_frames_without_samples() throws IOException {
        EncodedSound sound = EncodedSound.of(readCutStream());
        SoundClip clip = new VorbisCodec().decode(sound);

        Assertions.assertSame(SoundEncoding.OGG_VORBIS, sound.getEncoding());
        Assertions.assertEquals(CUT_STREAM_CHANNELS, clip.getChannelCount());
        Assertions.assertEquals(CUT_STREAM_SAMPLE_RATE, clip.getSampleRate());
        Assertions.assertEquals(CUT_STREAM_SAMPLE_FRAMES, clip.getFrameCount());
    }

    @Test
    void open_should_stream_the_decoded_samples_in_small_reads_and_again_after_a_rewind() throws IOException {
        EncodedSound sound = EncodedSound.of(readCutStream());
        SoundClip clip = new VorbisCodec().decode(sound);

        try (SoundStream stream = new VorbisCodec().open(sound)) {
            short[] first = readToEnd(stream);

            Assertions.assertEquals(CUT_STREAM_SAMPLE_FRAMES * CUT_STREAM_CHANNELS, first.length);
            Assertions.assertEquals(0, stream.read(new short[CUT_STREAM_CHANNELS], 1), "the stream stays at its end");

            for (int index = 0; index < first.length; index++) {
                Assertions.assertEquals(clip.getSample(index), first[index]);
            }

            stream.rewind();

            Assertions.assertArrayEquals(first, readToEnd(stream), "a rewound stream reads the same samples");
        }
    }

    @Test
    void decode_should_reject_an_ogg_vorbis_stream_without_audio_and_other_encodings() throws IOException {
        byte[] contents = readCutStream();
        EncodedSound headers = EncodedSound.of(Arrays.copyOf(contents, CUT_STREAM_HEADER_PAGES_BYTES));
        EncodedSound wave = new EncodedSound(SoundEncoding.WAVE, contents, CUT_STREAM_SAMPLE_RATE, CUT_STREAM_CHANNELS, -1);

        Assertions.assertThrows(IOException.class, () -> new VorbisCodec().decode(headers));
        Assertions.assertThrows(IOException.class, () -> new VorbisCodec().open(wave));
    }
}

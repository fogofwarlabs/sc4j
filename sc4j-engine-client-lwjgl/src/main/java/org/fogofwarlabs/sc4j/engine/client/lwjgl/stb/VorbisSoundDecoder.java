package org.fogofwarlabs.sc4j.engine.client.lwjgl.stb;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.audio.WaveData;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Decodes Ogg Vorbis files to 16-bit PCM with {@code stb_vorbis}, and every other file as RIFF WAVE ({@link SoundDecoder#WAVE}): the sound
 * decoder of the LWJGL platform.
 */
public final class VorbisSoundDecoder implements SoundDecoder {
    /**
     * The length of the Ogg page capture pattern {@code OggS} that starts an Ogg Vorbis file.
     */
    private static final int OGG_CAPTURE_PATTERN_BYTES = 4;

    private static final int MONO_CHANNELS = 1;
    private static final int STEREO_CHANNELS = 2;
    /**
     * The long block length in maximal frame sizes of {@code stb_vorbis}: one decoded frame holds up to one long block of samples per channel.
     */
    private static final int LONG_BLOCK_FRAME_SIZES = 2;

    /**
     * Creates a {@link WaveData} instance by decoding an Ogg Vorbis stream frame by frame up to its end. Frames without samples are skipped;
     * decoding ends when the decoder reports an error or a frame without samples reads no more input.
     *
     * @param input the complete file in native memory
     * @return the created {@link WaveData} instance
     * @throws IOException if the stream cannot be opened, has neither {@code 1} nor {@code 2} channels or holds no samples
     */
    private static @NotNull WaveData decodeVorbis(@NotNull ByteBuffer input) throws IOException {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long decoder = STBVorbis.stb_vorbis_open_memory(input, stack.mallocInt(1), null);

            if (decoder == MemoryUtil.NULL) {
                throw Exceptions.newIOException("Ogg Vorbis sound cannot be decoded.");
            }

            try {
                STBVorbisInfo info = STBVorbis.stb_vorbis_get_info(decoder, STBVorbisInfo.malloc(stack));
                int channels = info.channels();

                if (channels != MONO_CHANNELS && channels != STEREO_CHANNELS) {
                    throw Exceptions.newIOException("Ogg Vorbis sound has {0} channels.", channels);
                }

                ShortBuffer frame = MemoryUtil.memAllocShort(channels * info.max_frame_size() * LONG_BLOCK_FRAME_SIZES);

                try {
                    short[] samples = new short[frame.capacity()];
                    int sampleCount = 0;
                    int inputOffset = STBVorbis.stb_vorbis_get_file_offset(decoder);

                    while (true) {
                        int frameLength = STBVorbis.stb_vorbis_get_frame_short_interleaved(decoder, channels, frame);
                        int previousInputOffset = inputOffset;

                        inputOffset = STBVorbis.stb_vorbis_get_file_offset(decoder);

                        if (frameLength == 0) {
                            if (STBVorbis.stb_vorbis_get_error(decoder) != STBVorbis.VORBIS__no_error || inputOffset == previousInputOffset) {
                                break;
                            }

                            continue;
                        }

                        int frameSamples = frameLength * channels;

                        if (sampleCount + frameSamples > samples.length) {
                            samples = Arrays.copyOf(samples, Math.max(samples.length * 2, sampleCount + frameSamples));
                        }

                        frame.get(0, samples, sampleCount, frameSamples);
                        sampleCount += frameSamples;
                    }

                    if (sampleCount == 0) {
                        throw Exceptions.newIOException("Ogg Vorbis sound has no samples.");
                    }

                    byte[] contents = new byte[sampleCount * Short.BYTES];

                    ByteBuffer.wrap(contents).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples, 0, sampleCount);

                    return new WaveData(channels, info.sample_rate(), Short.SIZE, contents);
                } finally {
                    MemoryUtil.memFree(frame);
                }
            } finally {
                STBVorbis.stb_vorbis_close(decoder);
            }
        }
    }

    /**
     * Creates a {@link VorbisSoundDecoder} instance.
     */
    public VorbisSoundDecoder() {
    }

    /**
     * Decodes a sound file: Ogg Vorbis data to 16-bit PCM with {@code stb_vorbis}, any other file as mono or stereo 8-bit, 16-bit or 24-bit
     * PCM of a RIFF WAVE container ({@link WaveData#decode}).
     *
     * @param contents the complete file
     * @return the decoded samples
     * @throws IOException if the file is neither format, its container or sample format is unsupported or malformed, or it cannot be decoded
     */
    @Override
    public @NotNull WaveData decode(byte @NotNull [] contents) throws IOException {
        if (contents.length < OGG_CAPTURE_PATTERN_BYTES || contents[0] != 'O' || contents[1] != 'g' || contents[2] != 'g' || contents[3] != 'S') {
            return WaveData.decode(contents);
        }

        ByteBuffer input = MemoryUtil.memAlloc(contents.length);

        try {
            input.put(contents).flip();

            return decodeVorbis(input);
        } finally {
            MemoryUtil.memFree(input);
        }
    }
}

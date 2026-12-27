package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Decodes the sound files of one {@link SoundEncoding} into signed {@code 16}-bit PCM. The engine has {@link WaveCodec}; a client platform adds
 * the codecs of its libraries to its {@link SoundCodecs}.
 */
public interface SoundCodec {
    /**
     * @return the encoding of the files the codec decodes
     */
    @NotNull SoundEncoding getEncoding();


    /**
     * Opens a stream of the samples of a sound.
     *
     * @param sound the sound, of the codec's encoding
     * @return the opened stream, which the caller closes
     * @throws IOException if the sound is of another encoding or cannot be decoded
     */
    @NotNull SoundStream open(@NotNull EncodedSound sound) throws IOException;

    /**
     * Decodes every sample of a sound. The default reads a stream of the sound ({@link #open}) to its end, one second of sample frames at a time.
     *
     * @param sound the sound, of the codec's encoding
     * @return the decoded samples
     * @throws IOException if the sound is of another encoding, cannot be decoded or holds no samples
     */
    default @NotNull SoundClip decode(@NotNull EncodedSound sound) throws IOException {
        try (SoundStream stream = this.open(sound)) {
            int channels = stream.getChannelCount();
            int chunkFrames = stream.getSampleRate();
            short[] chunk = new short[chunkFrames * channels];
            short[] samples = new short[chunk.length];
            int sampleCount = 0;

            while (true) {
                int chunkSamples = stream.read(chunk, chunkFrames) * channels;

                if (chunkSamples == 0) {
                    break;
                }

                if (sampleCount + chunkSamples > samples.length) {
                    samples = Arrays.copyOf(samples, Math.max(samples.length * 2, sampleCount + chunkSamples));
                }

                System.arraycopy(chunk, 0, samples, sampleCount, chunkSamples);
                sampleCount += chunkSamples;
            }

            if (sampleCount == 0) {
                throw Exceptions.newIOException("{0} sound has no samples.", sound.getEncoding());
            }

            return new SoundClip(stream.getSampleRate(), channels, Arrays.copyOf(samples, sampleCount));
        }
    }
}

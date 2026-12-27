package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds the sound codecs of a client in their order: the first codec of a sound's encoding decodes it. A client platform puts its codecs
 * together; a mod that reads a format of its own adds a codec of its encoding to a copy of them.
 */
public final class SoundCodecs {
    /**
     * The codecs of RIFF WAVE files only ({@link WaveCodec}).
     */
    public static final @NotNull SoundCodecs WAVE = new SoundCodecs(List.of(new WaveCodec()));

    private final @NotNull List<@NotNull SoundCodec> codecs;

    /**
     * Creates a {@link SoundCodecs} instance.
     *
     * @param codecs the codecs, the one that decodes an encoding first before the others of that encoding; copied
     */
    public SoundCodecs(@NotNull List<@NotNull SoundCodec> codecs) {
        this.codecs = List.copyOf(codecs);
    }

    /**
     * @return the codecs in their order
     */
    public @NotNull List<@NotNull SoundCodec> getCodecs() {
        return this.codecs;
    }

    /**
     * Returns the codec that decodes an encoding.
     *
     * @param encoding the encoding
     * @return the first codec of the encoding, or {@code null} if no codec decodes it
     */
    public @Nullable SoundCodec findCodec(@NotNull SoundEncoding encoding) {
        for (SoundCodec codec : this.codecs) {
            if (codec.getEncoding() == encoding) {
                return codec;
            }
        }

        return null;
    }


    /**
     * Opens a stream of the samples of a sound with the codec of its encoding.
     *
     * @param sound the sound
     * @return the opened stream, which the caller closes
     * @throws IOException if no codec decodes the sound's encoding or the sound cannot be decoded
     */
    public @NotNull SoundStream open(@NotNull EncodedSound sound) throws IOException {
        return this.requireCodec(sound).open(sound);
    }

    /**
     * Decodes every sample of a sound with the codec of its encoding.
     *
     * @param sound the sound
     * @return the decoded samples
     * @throws IOException if no codec decodes the sound's encoding, or the sound cannot be decoded or holds no samples
     */
    public @NotNull SoundClip decode(@NotNull EncodedSound sound) throws IOException {
        return this.requireCodec(sound).decode(sound);
    }

    private @NotNull SoundCodec requireCodec(@NotNull EncodedSound sound) throws IOException {
        SoundCodec codec = this.findCodec(sound.getEncoding());

        if (codec == null) {
            throw Exceptions.newIOException("No codec decodes {0} sounds.", sound.getEncoding());
        }

        return codec;
    }
}

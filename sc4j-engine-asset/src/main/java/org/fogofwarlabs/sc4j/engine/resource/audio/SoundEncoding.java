package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Names one sound file format and reads the sample format and length of its files without decoding them ({@link EncodedSound}). Encodings
 * are open keys: the engine declares {@link #WAVE} and {@link #OGG_VORBIS}, and a mod declares the encodings of its own formats the same way, as
 * constants of its own subclasses. Encodings compare by identity; a {@link SoundCodec} decodes the files of one encoding.
 */
public abstract class SoundEncoding {
    /**
     * RIFF WAVE files of mono or stereo 8-bit, 16-bit or 24-bit PCM, of the plain or the extensible format.
     */
    public static final @NotNull SoundEncoding WAVE = new WaveEncoding();
    /**
     * Ogg Vorbis files: every file that starts with the Ogg page capture pattern {@code OggS}.
     */
    public static final @NotNull SoundEncoding OGG_VORBIS = new OggVorbisEncoding();

    private final @NotNull String name;

    /**
     * Creates a {@link SoundEncoding} instance.
     *
     * @param name the name of the encoding, for diagnostics, such as {@code "RIFF WAVE"}
     * @throws IllegalArgumentException if the name is blank
     */
    protected SoundEncoding(@NotNull String name) {
        if (name.isBlank()) {
            throw Exceptions.newIllegalArgumentException("A sound encoding needs a name.");
        }

        this.name = name;
    }

    /**
     * @return the name of the encoding, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }


    /**
     * Tells from the start of a file whether the file is of this encoding.
     *
     * @param contents the complete file
     * @return {@code true} if the file is of this encoding, {@code false} otherwise
     */
    public abstract boolean accepts(byte @NotNull [] contents);

    /**
     * Reads the sample format and the length of a file of this encoding without decoding its samples. The sound keeps the array without a copy;
     * the caller does not change it afterwards.
     *
     * @param contents the complete file
     * @return the read sound
     * @throws IOException if the file is not of this encoding or is malformed
     */
    public abstract @NotNull EncodedSound read(byte @NotNull [] contents) throws IOException;

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the name of the encoding.
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}

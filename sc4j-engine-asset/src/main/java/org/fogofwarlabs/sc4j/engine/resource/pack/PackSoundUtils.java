package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads a sound file of a pack without decoding its samples: a RIFF WAVE PCM or an Ogg Vorbis file ({@link EncodedSound#of}).
 */
final class PackSoundUtils {
    /**
     * Reads a sound.
     *
     * @param source the pack files
     * @param path   the pack path of the sound file
     * @return the sound
     * @throws IOException if the file cannot be read, is neither a RIFF WAVE PCM nor an Ogg Vorbis file, or is malformed
     */
    static @NotNull EncodedSound read(@NotNull ResourceFiles source, @NotNull String path) throws IOException {
        byte[] contents = source.read(path);

        try {
            return EncodedSound.of(contents);
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "{0}: the sound is not a readable WAV or Ogg Vorbis file: {1}", path, exception.getMessage());
        }
    }


    private PackSoundUtils() {
    }
}

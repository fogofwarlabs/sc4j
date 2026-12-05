package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Decodes a sound file into PCM samples: the decoder of the client platform ({@link ClientPlatform#getSoundDecoder}). One decoder serves every
 * sound of a client: its own files, map sounds and menu sounds.
 */
@FunctionalInterface
public interface SoundDecoder {
    /**
     * The decoder of RIFF WAVE PCM files only ({@link WaveData#decode}).
     */
    @NotNull SoundDecoder WAVE = WaveData::decode;

    /**
     * Decodes a sound file.
     *
     * @param contents the complete file
     * @return the decoded samples
     * @throws IOException if the file's format is not one the decoder reads, or the file is malformed
     */
    @NotNull WaveData decode(byte @NotNull [] contents) throws IOException;
}

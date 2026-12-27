package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * The encoding of RIFF WAVE PCM files ({@link SoundEncoding#WAVE}).
 */
final class WaveEncoding extends SoundEncoding {
    private static final int RIFF_HEADER_BYTES = 12;

    /**
     * Creates a {@link WaveEncoding} instance.
     */
    WaveEncoding() {
        super("RIFF WAVE");
    }


    /**
     * Tells from the start of a file whether the file is of this encoding.
     *
     * @param contents the complete file
     * @return {@code true} if the file starts with the RIFF and WAVE ids, {@code false} otherwise
     */
    @Override
    public boolean accepts(byte @NotNull [] contents) {
        return contents.length >= RIFF_HEADER_BYTES && contents[0] == 'R' && contents[1] == 'I' && contents[2] == 'F' && contents[3] == 'F' &&
               contents[8] == 'W' && contents[9] == 'A' && contents[10] == 'V' && contents[11] == 'E';
    }

    /**
     * Reads the sample format and the length of a file of this encoding without decoding its samples. The sound keeps the array without a copy;
     * the caller does not change it afterwards.
     *
     * @param contents the complete file
     * @return the read sound
     * @throws IOException if the file is not a mono or stereo 8-bit, 16-bit or 24-bit PCM RIFF WAVE file or is malformed
     */
    @Override
    public @NotNull EncodedSound read(byte @NotNull [] contents) throws IOException {
        WaveLayout layout = WaveLayout.read(ByteBuffer.wrap(contents));

        return new EncodedSound(this, contents, layout.getSampleRate(), layout.getChannels(), layout.getFrameCount());
    }
}

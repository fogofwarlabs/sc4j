package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Checks that the sound bank shares one buffer among equal sounds, uploads a sound on its first load and releases its buffers.
 */
final class SoundBankTest {
    private static final int SAMPLE_RATE = 1000;
    private static final int FRAMES = 10;
    private static final int WAVE_HEADER_BYTES = 44;
    private static final int CHUNK_HEADER_BYTES = 8;
    private static final int FORMAT_CHUNK_BYTES = 16;
    private static final short PCM_FORMAT = 1;
    private static final short MONO = 1;

    private static @NotNull EncodedSound createSound() throws IOException {
        int dataBytes = FRAMES * Short.BYTES;
        ByteBuffer wave = ByteBuffer.allocate(WAVE_HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN);

        wave.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(WAVE_HEADER_BYTES - CHUNK_HEADER_BYTES + dataBytes);
        wave.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        wave.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(FORMAT_CHUNK_BYTES).putShort(PCM_FORMAT).putShort(MONO);
        wave.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * Short.BYTES).putShort((short) Short.BYTES).putShort((short) Short.SIZE);
        wave.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);

        return EncodedSound.of(wave.array());
    }

    @Test
    void load_should_share_one_buffer_among_equal_sounds_until_it_is_released() throws IOException {
        EncodedSound click = createSound();
        EncodedSound sameBytes = createSound();

        try (AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0L));
             SoundBank bank = new SoundBank(mixer, SoundCodecs.WAVE)) {
            AudioBuffer buffer = bank.load(click);

            Assertions.assertSame(buffer, bank.load(click), "a sound is uploaded once");
            Assertions.assertEquals(FRAMES, buffer.getFrameCount());
            Assertions.assertSame(buffer, bank.load(sameBytes), "a sound of the same file shares the buffer");
            Assertions.assertEquals(1, bank.getSize());

            Assertions.assertTrue(bank.release(sameBytes));
            Assertions.assertFalse(bank.isLoaded(click));
            Assertions.assertFalse(bank.release(click));
            Assertions.assertNotSame(buffer, bank.load(click), "a released sound is uploaded again");

            bank.close();

            Assertions.assertEquals(0, bank.getSize());
        }
    }
}

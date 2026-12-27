package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Shares one buffer per sound among the sounds that play it: the bank decodes a sound with its codecs and uploads it when it is first loaded
 * ({@link #load}), and every later load of an equal {@link EncodedSound}, such as the sound of another load of the same resource, returns the
 * same buffer. Sound channels borrow the buffers ({@code owned = false} in {@link SoundChannels#play}); the bank releases them.
 * <p>
 * Used from the client thread. A buffer is released only while no voice holds it: the caller stops or clears the channels that play it first.
 */
public final class SoundBank implements AutoCloseable {
    private final @NotNull AudioMixer mixer;
    private final @NotNull SoundCodecs codecs;

    private final @NotNull Map<@NotNull EncodedSound, @NotNull AudioBuffer> buffers;

    /**
     * Creates a {@link SoundBank} instance without buffers.
     *
     * @param mixer  the mixer whose device holds the buffers
     * @param codecs the codecs that decode the sounds, such as the client platform's
     */
    public SoundBank(@NotNull AudioMixer mixer, @NotNull SoundCodecs codecs) {
        this.mixer  = mixer;
        this.codecs = codecs;

        this.buffers = new HashMap<>();
    }

    /**
     * @return the number of loaded buffers
     */
    public int getSize() {
        return this.buffers.size();
    }

    /**
     * @param sound the sound
     * @return {@code true} if the bank holds a buffer of the sound, {@code false} otherwise
     */
    public boolean isLoaded(@NotNull EncodedSound sound) {
        return this.buffers.containsKey(sound);
    }


    /**
     * Returns the buffer of a sound, decoded and uploaded when the sound is first loaded.
     *
     * @param sound the sound
     * @return the shared buffer, which the bank releases
     * @throws IOException              if no codec decodes the sound's encoding, or the sound cannot be decoded or holds no samples
     * @throws IllegalArgumentException if the device cannot play the sound's channel count
     * @throws IllegalStateException    if the mixer is closed or the upload fails
     */
    public @NotNull AudioBuffer load(@NotNull EncodedSound sound) throws IOException {
        AudioBuffer buffer = this.buffers.get(sound);

        if (buffer == null) {
            buffer = this.mixer.createBuffer(this.codecs.decode(sound));

            this.buffers.put(sound, buffer);
        }

        return buffer;
    }

    /**
     * Releases the buffer of a sound or of an equal sound; a later load decodes and uploads the sound again. No voice may hold the buffer.
     *
     * @param sound the sound
     * @return {@code true} if the bank held a buffer of the sound, {@code false} otherwise
     */
    public boolean release(@NotNull EncodedSound sound) {
        AudioBuffer buffer = this.buffers.remove(sound);

        if (buffer == null) {
            return false;
        }

        buffer.release();

        return true;
    }


    /**
     * Releases every buffer. No voice may hold one of them. Never throws.
     */
    @Override
    public void close() {
        for (AudioBuffer buffer : this.buffers.values()) {
            buffer.release();
        }

        this.buffers.clear();
    }
}

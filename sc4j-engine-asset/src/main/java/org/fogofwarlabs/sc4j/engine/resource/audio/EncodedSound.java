package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Holds one sound file as it is stored, with its encoding, its sample format and its length, read without decoding its samples
 * ({@link ResourceTypes#SOUND}). A {@link SoundCodec} of its encoding decodes it, at once ({@link SoundCodec#decode}) or bit by bit
 * ({@link SoundCodec#open}).
 * <p>
 * A sound keeps the array of its file without a copy; whoever creates it does not change the array afterwards. A reader takes a read-only
 * view of the file ({@link #getContentBuffer()}) instead of a copy ({@link #getContents()}). Two sounds of the same encoding, sample format,
 * length and file bytes are equal, so the sounds of two loads of one resource are equal.
 */
public final class EncodedSound {
    /**
     * Creates an {@link EncodedSound} instance of a file of an engine encoding: an Ogg Vorbis file ({@link SoundEncoding#OGG_VORBIS}) if it
     * starts with the Ogg page capture pattern, else a RIFF WAVE file ({@link SoundEncoding#WAVE}). The sound keeps the array without a copy.
     *
     * @param contents the complete file
     * @return the created {@link EncodedSound} instance
     * @throws IOException if the file is of neither encoding or is malformed
     */
    public static @NotNull EncodedSound of(byte @NotNull [] contents) throws IOException {
        SoundEncoding encoding = SoundEncoding.OGG_VORBIS.accepts(contents) ? SoundEncoding.OGG_VORBIS : SoundEncoding.WAVE;

        return encoding.read(contents);
    }


    private final @NotNull SoundEncoding encoding;
    private final byte @NotNull [] contents;

    private final int sampleRate;
    private final int channelCount;
    private final int frameCount;

    /**
     * The hash code of the sound, {@code 0} until it is first computed.
     */
    private int hash;

    /**
     * Creates an {@link EncodedSound} instance that keeps the array of its file without a copy.
     *
     * @param encoding     the encoding of the file
     * @param contents     the complete file
     * @param sampleRate   the number of sample frames per second, at least {@code 1}
     * @param channelCount the number of channels, at least {@code 1}
     * @param frameCount   the number of sample frames the file declares, {@code -1} if it declares none
     * @throws IllegalArgumentException if the rate or the channel count is below {@code 1}, or the frame count below {@code -1}
     */
    public EncodedSound(@NotNull SoundEncoding encoding, byte @NotNull [] contents, int sampleRate, int channelCount, int frameCount) {
        if (sampleRate < 1 || channelCount < 1 || frameCount < -1) {
            throw Exceptions.newIllegalArgumentException("Invalid sound format: {0} Hz, {1} channels, {2} frames",
                                                         sampleRate, channelCount, frameCount);
        }

        this.encoding = encoding;
        this.contents = contents;

        this.sampleRate   = sampleRate;
        this.channelCount = channelCount;
        this.frameCount   = frameCount;

        this.hash = 0;
    }

    /**
     * @return the encoding of the file
     */
    public @NotNull SoundEncoding getEncoding() {
        return this.encoding;
    }

    /**
     * @return the length of the file in bytes
     */
    public int getLength() {
        return this.contents.length;
    }

    /**
     * @return a copy of the file
     */
    public byte @NotNull [] getContents() {
        return this.contents.clone();
    }

    /**
     * @return a read-only view of the file, positioned at its start; each call returns a new view
     */
    public @NotNull ByteBuffer getContentBuffer() {
        return ByteBuffer.wrap(this.contents).asReadOnlyBuffer();
    }

    /**
     * @return the number of sample frames per second
     */
    public int getSampleRate() {
        return this.sampleRate;
    }

    /**
     * @return the number of channels
     */
    public int getChannelCount() {
        return this.channelCount;
    }

    /**
     * @return the number of sample frames the file declares, {@code -1} if it declares none; a decoder may give a few frames less
     */
    public int getFrameCount() {
        return this.frameCount;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two sounds are equal when their encodings are the same object and their sample formats, frame counts and file bytes are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }

        return other instanceof EncodedSound sound &&
               this.encoding == sound.encoding &&
               this.sampleRate == sound.sampleRate &&
               this.channelCount == sound.channelCount &&
               this.frameCount == sound.frameCount &&
               this.hashCode() == sound.hashCode() &&
               Arrays.equals(this.contents, sound.contents);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Returns the hash code of the file bytes, computed once, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        int code = this.hash;

        if (code == 0) {
            code      = Arrays.hashCode(this.contents);
            this.hash = code;
        }

        return code;
    }
}

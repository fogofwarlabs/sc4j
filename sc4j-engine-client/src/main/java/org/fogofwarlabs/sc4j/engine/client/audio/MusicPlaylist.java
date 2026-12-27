package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Plays a list of tracks of a {@link ResourceProvider} as {@link StreamingSound}s on its own bus under the master bus. After a track ends the
 * list goes on with the track {@link #selectNextTrack} chooses, by default the next one, from the first again after the last; a list of one
 * track loops.
 * <p>
 * A new list fades in from its first track while the track that played before fades out, both over {@link #getFadeMilliseconds()}. Asking for
 * the playing list keeps it playing; an empty list fades the music out. The tracks of one list play one after the other without a fade. A track
 * that cannot be read or decoded is logged and skipped; the music stops when every track of the list failed in a row.
 * <p>
 * Used from the client thread. {@link #update} on the interface clock starts the next track when one ends and closes the faded-out tracks; the
 * mixer's update ({@link AudioMixer#update}) runs the fades and feeds the tracks.
 */
public class MusicPlaylist implements AutoCloseable {
    /**
     * The default time of the fades between two lists in milliseconds.
     */
    public static final long DEFAULT_FADE_MILLISECONDS = 1000;

    private static final @NotNull Logger LOGGER = Logger.of(MusicPlaylist.class);
    private static final float SILENT = 0.0f;
    private static final float FULL = 1.0f;

    private final @NotNull AudioMixer mixer;
    private final @NotNull SoundCodecs codecs;
    private final @NotNull Executor decoder;
    private final @NotNull AudioBus bus;

    private final @NotNull List<@NotNull ResourceKey> tracks;
    private final @NotNull List<@NotNull StreamingSound> fadingOut;
    private @Nullable ResourceProvider resources;
    private int trackIndex;
    private @Nullable StreamingSound sound;
    /**
     * The number of tracks in a row that could not be opened, failed to decode or held no samples.
     */
    private int failedTracks;

    private long fadeMilliseconds;

    /**
     * Creates a {@link MusicPlaylist} instance at full volume that plays nothing until {@link #play}.
     *
     * @param mixer   the client's audio mixer
     * @param codecs  the codecs that decode the tracks, such as the client platform's
     * @param decoder runs the decoding of the tracks, for example the background lane of the client's work
     * @throws IllegalStateException if the mixer is closed
     */
    public MusicPlaylist(@NotNull AudioMixer mixer, @NotNull SoundCodecs codecs, @NotNull Executor decoder) {
        this.mixer   = mixer;
        this.codecs  = codecs;
        this.decoder = decoder;
        this.bus     = mixer.createBus();

        this.tracks       = new ArrayList<>();
        this.fadingOut    = new ArrayList<>();
        this.resources    = null;
        this.trackIndex   = -1;
        this.sound        = null;
        this.failedTracks = 0;

        this.fadeMilliseconds = DEFAULT_FADE_MILLISECONDS;
    }

    /**
     * @return the bus of the music, under the master bus
     */
    public @NotNull AudioBus getBus() {
        return this.bus;
    }

    /**
     * @return the music volume, the gain of the music bus from {@code 0} to {@code 1}
     */
    public float getVolume() {
        return this.bus.getGain();
    }

    /**
     * Sets the music volume; {@code 0} silences the music, which keeps its place in the list.
     *
     * @param volume the music volume, clamped to {@code 0} through {@code 1}
     */
    public void setVolume(float volume) {
        this.bus.setGain(volume);
    }

    /**
     * @return the time of the fades between two lists in milliseconds
     */
    public long getFadeMilliseconds() {
        return this.fadeMilliseconds;
    }

    /**
     * Sets the time of the fades between two lists, from the next {@link #play} on.
     *
     * @param fadeMilliseconds the time in milliseconds; {@code 0} or less switches at once
     */
    public void setFadeMilliseconds(long fadeMilliseconds) {
        this.fadeMilliseconds = fadeMilliseconds;
    }

    /**
     * @return the resource key of the track that plays, or {@code null} if the music is stopped
     */
    public @Nullable ResourceKey getTrack() {
        return this.trackIndex >= 0 ? this.tracks.get(this.trackIndex) : null;
    }

    /**
     * @return the tracks of the list that plays, empty if the music is stopped
     */
    public @NotNull List<@NotNull ResourceKey> getTracks() {
        return List.copyOf(this.tracks);
    }

    /**
     * @return the sound of the track that plays, or {@code null} if the music is stopped
     */
    public @Nullable StreamingSound getSound() {
        return this.sound;
    }


    /**
     * Fades to a list of tracks from its first track, unless the same list of the same provider plays already.
     *
     * @param resources the provider of the tracks, read as {@link ResourceTypes#SOUND} resources
     * @param tracks    the resource keys of the tracks in their order; empty fades the music out
     */
    public void play(@NotNull ResourceProvider resources, @NotNull List<@NotNull ResourceKey> tracks) {
        if (resources == this.resources && tracks.equals(this.tracks) && this.trackIndex >= 0) {
            return;
        }

        StreamingSound previous = this.sound;

        this.clearList();

        if (previous != null) {
            this.fadeOut(previous);
        }

        if (tracks.isEmpty()) {
            return;
        }

        this.resources = resources;
        this.tracks.addAll(tracks);

        this.startTrack(0, true);
    }

    /**
     * Stops the music at once, the tracks that fade out included, and forgets its list.
     */
    public void stop() {
        StreamingSound current = this.sound;

        this.clearList();

        if (current != null) {
            current.close();
        }

        for (StreamingSound faded : this.fadingOut) {
            faded.close();
        }

        this.fadingOut.clear();
    }

    /**
     * Starts the next track of the list when the current one ended and closes the tracks that faded out.
     *
     * @param nowMilliseconds the interface clock in milliseconds
     */
    public void update(long nowMilliseconds) {
        for (StreamingSound faded : List.copyOf(this.fadingOut)) {
            if (faded.isClosed() || !faded.isFading()) {
                faded.close();
                this.fadingOut.remove(faded);
            }
        }

        StreamingSound current = this.sound;

        if (current != null && current.isClosed()) {
            this.sound = null;

            if (current.isFailed() || !current.hasQueued()) {
                this.failedTracks++;
            } else {
                this.failedTracks = 0;
            }

            this.startTrack(this.selectNextTrack(this.trackIndex), false);
        }
    }

    /**
     * Chooses the track that plays after a track of the list ended.
     *
     * @param trackIndex the index of the track that ended in {@link #getTracks()}
     * @return the index of the next track in {@link #getTracks()}; by default the next one, the first after the last
     */
    protected int selectNextTrack(int trackIndex) {
        return (trackIndex + 1) % this.tracks.size();
    }

    /**
     * Starts a track of the list, or the first one after it that opens. Stops the music once every track of the list failed in a row.
     *
     * @param firstIndex the index of the first track to try
     * @param fadeIn     whether the track fades in from silence
     */
    private void startTrack(int firstIndex, boolean fadeIn) {
        ResourceProvider provider = this.resources;
        boolean loop = this.tracks.size() == 1;

        for (int step = 0; this.failedTracks < this.tracks.size() && provider != null; step++) {
            int index = Math.floorMod(firstIndex + step, this.tracks.size());
            ResourceKey track = this.tracks.get(index);

            try {
                StreamingSound started = this.openTrack(provider, track);

                started.setLooping(loop);

                if (fadeIn && this.fadeMilliseconds > 0) {
                    started.setGain(SILENT);
                    started.fadeTo(FULL, this.fadeMilliseconds);
                }

                started.start();

                this.sound      = started;
                this.trackIndex = index;

                return;
            } catch (IOException | RuntimeException exception) {
                LOGGER.warning("MUSIC TRACK SKIPPED: {0} ({1})", track, exception.getMessage());

                this.failedTracks++;
            }
        }

        if (provider != null) {
            LOGGER.warning("MUSIC STOPPED: no track of {0} plays", this.tracks);
        }

        this.clearList();
    }

    private @NotNull StreamingSound openTrack(@NotNull ResourceProvider provider, @NotNull ResourceKey track) throws IOException {
        SoundStream stream = this.codecs.open(provider.load(ResourceTypes.SOUND, track));

        try {
            return this.mixer.createStreamingSound(this.bus, stream, this.decoder);
        } catch (RuntimeException exception) {
            stream.close();

            throw exception;
        }
    }

    private void fadeOut(@NotNull StreamingSound faded) {
        if (this.fadeMilliseconds <= 0) {
            faded.close();

            return;
        }

        faded.setLooping(false);
        faded.fadeTo(SILENT, this.fadeMilliseconds);
        this.fadingOut.add(faded);
    }

    private void clearList() {
        this.tracks.clear();

        this.resources    = null;
        this.trackIndex   = -1;
        this.sound        = null;
        this.failedTracks = 0;
    }


    /**
     * Stops the music and closes its tracks. The bus and the mixer stay open.
     */
    @Override
    public void close() {
        this.stop();
    }
}

package org.fogofwarlabs.sc4j.engine.client.audio;

import org.jetbrains.annotations.NotNull;

/**
 * Plays a sound on the highest-numbered free channel. When every channel plays, it replaces the first preemptible sound of the lowest priority
 * below its own. A sound that conflicts with a playing sound ({@link SoundCue#conflictsWith}) does not play.
 */
public final class PriorityChannelPolicy implements ChannelPolicy {
    /**
     * Creates a {@link PriorityChannelPolicy} instance.
     */
    public PriorityChannelPolicy() {
    }

    /**
     * Chooses the channel of a new sound.
     *
     * @param channels the channels to choose from
     * @param cue      the new sound
     * @return the channel index, or {@link #NO_CHANNEL} if the sound does not play
     */
    @Override
    public int selectChannel(@NotNull SoundChannels channels, @NotNull SoundCue cue) {
        int available = NO_CHANNEL;
        int replacement = NO_CHANNEL;
        int lowestPriority = cue.getPriority();

        for (int channel = 0; channel < channels.getChannelCount(); channel++) {
            if (!channels.isPlaying(channel)) {
                available = channel;

                continue;
            }

            SoundCue playing = channels.findCue(channel);

            if (playing == null) {
                continue;
            }

            if (cue.conflictsWith(playing)) {
                return NO_CHANNEL;
            }

            if (playing.isPreemptible() && playing.getPriority() < lowestPriority) {
                replacement    = channel;
                lowestPriority = playing.getPriority();
            }
        }

        return available != NO_CHANNEL ? available : replacement;
    }
}

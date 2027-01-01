package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides whether a participant whose join a published room accepted becomes a member of the room ({@link LinkRoomDirectory#poll}): the
 * rules a game keeps beyond the join check of the session identity and the password, such as a member cap or data the
 * game assigns each member, for example its address in the game. An admitted participant joins the network's overlay; a refused
 * participant's channel is closed with the refusal ({@link ParticipantChannel#refuse}), which its join reports as
 * {@link ChannelFailure#JOIN_REFUSED} with the refusal ({@link LinkRoomJoin#findRefusal()}). The channel of an admitted participant the overlay
 * cannot take is closed ({@link #onAdmissionFailed}).
 */
@FunctionalInterface
public interface LinkAdmission {
    /**
     * The admission of every participant that passed the join check.
     */
    @NotNull LinkAdmission ALL = (room, channel) -> null;

    /**
     * Decides on a participant whose join a published room accepted. A game that assigns data to its members assigns it here, before it admits
     * the participant.
     *
     * @param room    the published room the participant joined
     * @param channel the participant's open channel, naming the participant ({@link ParticipantChannel#getPeer})
     * @return why the participant is refused, for example {@link JoinRefusal#ROOM_FULL}, or {@code null} to admit it
     */
    @Nullable JoinRefusal findRefusal(@NotNull HostedRoom room, @NotNull ParticipantChannel channel);

    /**
     * Called when a participant this admission admitted cannot join the overlay, for example because the session holds the most channels it
     * allows: the directory has closed its channel. A game that assigned data to the participant in {@link #findRefusal} releases it here. The
     * default does nothing.
     *
     * @param room    the published room the participant joined
     * @param channel the participant's closed channel
     * @param failure why the overlay did not take the participant
     */
    default void onAdmissionFailed(@NotNull HostedRoom room, @NotNull ParticipantChannel channel, @NotNull RuntimeException failure) {
    }
}

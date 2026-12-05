package org.fogofwarlabs.sc4j.beaconlink.api;

import org.jetbrains.annotations.NotNull;

/**
 * Decides whether a participant whose join a published room accepted becomes a member of the room ({@link LinkRoomDirectory#poll}): the rules a
 * game keeps beyond the join check of the engine version, the session identity and the password, such as a member cap or data the game assigns
 * each member, for example its address in the game. An admitted participant joins the network's overlay; a refused participant's channel is
 * closed, which its join reports as {@link ChannelFailure#CLOSED_BY_PEER}, and so is the channel of an admitted participant the overlay cannot
 * take ({@link #onAdmissionFailed}).
 */
@FunctionalInterface
public interface LinkAdmission {
    /**
     * The admission of every participant that passed the join check.
     */
    @NotNull LinkAdmission ALL = (room, channel) -> true;

    /**
     * Decides on a participant whose join a published room accepted. A game that assigns data to its members assigns it here, before it admits
     * the participant.
     *
     * @param room    the published room the participant joined
     * @param channel the participant's open channel, naming the participant ({@link ParticipantChannel#getPeer})
     * @return {@code true} to admit the participant, {@code false} to refuse it
     */
    boolean admit(@NotNull HostedRoom room, @NotNull ParticipantChannel channel);

    /**
     * Called when a participant this admission admitted cannot join the overlay, for example because the session holds the most channels it
     * allows: the directory has closed its channel. A game that assigned data to the participant in {@link #admit} releases it here. The default
     * does nothing.
     *
     * @param room    the published room the participant joined
     * @param channel the participant's closed channel
     * @param failure why the overlay did not take the participant
     */
    default void onAdmissionFailed(@NotNull HostedRoom room, @NotNull ParticipantChannel channel, @NotNull RuntimeException failure) {
    }
}

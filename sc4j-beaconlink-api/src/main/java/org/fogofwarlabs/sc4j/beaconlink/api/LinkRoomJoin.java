package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the join of a Beacon.Link room over the channel to its host ({@link LinkRoomDirectory#join}): the join's refusal is the channel's,
 * and the channel's state and failure show how the join goes, for example a guest whose pair finds no path
 * ({@link ChannelFailure#PAIR_CANNOT_CONNECT}) or whom the host's session or admission refused ({@link ChannelFailure#JOIN_REFUSED}).
 */
public final class LinkRoomJoin implements RoomJoin<LinkParticipant> {
    private final @NotNull ParticipantChannel channel;

    /**
     * Creates a {@link LinkRoomJoin} instance.
     *
     * @param channel the channel to the room's host
     */
    LinkRoomJoin(@NotNull ParticipantChannel channel) {
        this.channel = channel;
    }

    /**
     * @return the host's participant
     */
    @Override
    public @NotNull LinkParticipant getHost() {
        return this.channel.getPeer();
    }

    /**
     * Returns no password: the host's session checks the password of a private room before the channel opens
     * ({@link HostedRoom#isCheckingPassword()}), so the guest's lobby greets without it.
     *
     * @return the empty password
     */
    @Override
    public @NotNull String getPassword() {
        return "";
    }

    /**
     * @return why the host's session or its room admission refused the join, or {@code null} if neither did
     */
    @Override
    public @Nullable JoinRefusal findRefusal() {
        return this.channel.findJoinRefusal();
    }

    /**
     * @return the channel to the room's host
     */
    public @NotNull ParticipantChannel getChannel() {
        return this.channel;
    }

    /**
     * @return the state of the channel to the room's host
     */
    public @NotNull ChannelState getState() {
        return this.channel.getState();
    }

    /**
     * @return why the channel to the room's host closed, or {@code null} while it is connecting or open, or if its owner closed it
     */
    public @Nullable ChannelFailure findFailure() {
        return this.channel.findFailure();
    }
}

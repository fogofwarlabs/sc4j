package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the join of a Beacon.Link room over the channel to its host ({@link LinkRoomDirectory#join}): the join's refusal is the channel's, and
 * the channel's state and failure show how the join goes, for example a joiner whose pair finds no path ({@link ChannelFailure#PAIR_CANNOT_CONNECT})
 * or whom the host's admission refused ({@link ChannelFailure#CLOSED_BY_PEER}).
 */
public final class LinkRoomJoin implements RoomJoin<LinkParticipant> {
    private final @NotNull ParticipantChannel channel;
    private final @NotNull String password;

    /**
     * Creates a {@link LinkRoomJoin} instance.
     *
     * @param channel  the channel to the room's host
     * @param password the password of a private room, empty for a public room
     */
    LinkRoomJoin(@NotNull ParticipantChannel channel, @NotNull String password) {
        this.channel  = channel;
        this.password = password;
    }

    /**
     * @return the host's participant
     */
    @Override
    public @NotNull LinkParticipant getHost() {
        return this.channel.getPeer();
    }

    /**
     * @return the password of a private room, empty for a public room
     */
    @Override
    public @NotNull String getPassword() {
        return this.password;
    }

    /**
     * @return why the host's session refused the channel of the join, or {@code null} if it did not
     */
    @Override
    public @Nullable JoinRefusal getRefusal() {
        return this.channel.getJoinRefusal();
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
    public @Nullable ChannelFailure getFailure() {
        return this.channel.getFailure();
    }
}

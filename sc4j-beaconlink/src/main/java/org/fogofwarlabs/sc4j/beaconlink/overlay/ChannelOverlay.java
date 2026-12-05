package org.fogofwarlabs.sc4j.beaconlink.overlay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DatagramPorts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Carries datagrams by participant over the channels of a Beacon.Link session ({@link LinkOverlay}). The participants' channels form one link
 * by participant, shared by port ({@link DatagramPorts}): every channel datagram of the overlay is its port number (one byte) and the port's
 * datagram, and a port's receive takes the channels' datagrams in turn and queues those of other ports at their ports. The session's poll
 * maintains the overlay ({@link #maintain()}): a kept participant whose channel closed gets a new one, at most once per
 * {@value #REOPEN_INTERVAL_MILLIS} ms.
 */
public final class ChannelOverlay implements LinkOverlay {
    /**
     * The shortest time between two opens of a kept participant's channel.
     */
    static final long REOPEN_INTERVAL_MILLIS = 2000L;

    private static final @NotNull Logger LOGGER = Logger.of(ChannelOverlay.class);

    /**
     * The participants' channels as one link by participant: a send goes on the target's open channel, a receive takes the next datagram of
     * the channels in turn.
     */
    private final class ChannelLink implements DatagramLink<LinkParticipant> {
        private int nextChannel;

        private ChannelLink() {
            this.nextChannel = 0;
        }

        /**
         * @return the longest datagram the link carries, in bytes: a channel's payload
         */
        @Override
        public int getMaximumDatagramLength() {
            return ParticipantChannel.MAXIMUM_PAYLOAD_LENGTH;
        }


        /**
         * Sends a datagram on the channel to a participant. A datagram to a participant that was not added, whose channel is not open or
         * whose channel does not take it is dropped, as a datagram link may drop any datagram.
         *
         * @param datagram the datagram, read from its position to its limit
         * @param target   the receiver
         */
        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull LinkParticipant target) {
            ParticipantChannel channel = ChannelOverlay.this.channels.get(target);

            if (channel != null && channel.getState() == ChannelState.OPEN) {
                channel.send(datagram);
            }
        }

        /**
         * Receives the next datagram of the participants' channels, taking the channels in turn.
         *
         * @param buffer the buffer that receives the datagram
         * @return the sender, or {@code null} if no channel holds a datagram
         */
        @Override
        public @Nullable LinkParticipant receive(@NotNull ByteBuffer buffer) {
            ParticipantChannel[] snapshot = ChannelOverlay.this.channelSnapshot;

            for (int checked = 0; checked < snapshot.length; checked++) {
                ParticipantChannel channel = snapshot[(this.nextChannel + checked) % snapshot.length];

                if (channel.receive(buffer) != ParticipantChannel.NO_DATAGRAM) {
                    this.nextChannel = (this.nextChannel + checked + 1) % snapshot.length;

                    return channel.getPeer();
                }
            }

            return null;
        }

        /**
         * Closes the link: the overlay closes the channels itself.
         */
        @Override
        public void close() {
        }
    }


    private final @NotNull BeaconLinkSession session;
    private final @NotNull ProtocolClock clock;

    private final @NotNull Map<@NotNull LinkParticipant, @NotNull ParticipantChannel> channels;
    private @NotNull ParticipantChannel @NotNull [] channelSnapshot;

    private final @NotNull Map<@NotNull LinkParticipant, @NotNull Long> keptOpenMillis;

    private final @NotNull DatagramPorts<LinkParticipant> ports;

    private boolean closed;

    /**
     * Creates a {@link ChannelOverlay} instance over a session's channels.
     *
     * @param session the session, which polls the channels and maintains the overlay
     * @param clock   the protocol clock of the session, which times the reopens of kept participants' channels
     */
    public ChannelOverlay(@NotNull BeaconLinkSession session, @NotNull ProtocolClock clock) {
        this.session = session;
        this.clock   = clock;

        this.channels        = new LinkedHashMap<>();
        this.channelSnapshot = new ParticipantChannel[0];

        this.keptOpenMillis = new LinkedHashMap<>();

        this.ports = new DatagramPorts<>(new ChannelLink());

        this.closed = false;
    }

    /**
     * @return the participant of the overlay's session
     */
    @Override
    public @NotNull LinkParticipant getParticipant() {
        return this.session.getParticipant();
    }

    /**
     * @return the participants added to the overlay, in the order they were added
     */
    @Override
    public @NotNull List<@NotNull LinkParticipant> getParticipants() {
        return List.copyOf(this.channels.keySet());
    }

    /**
     * @param participant the participant
     * @return the overlay's channel to the participant, or {@code null} if the participant was not added
     */
    @Override
    public @Nullable ParticipantChannel getChannel(@NotNull LinkParticipant participant) {
        return this.channels.get(participant);
    }


    /**
     * Adds a participant: the overlay takes the session's channel to it, or opens one ({@link BeaconLinkSession#openChannel}); the other
     * participant adds this one too. A participant whose channel closed gets a new channel. Adding a participant again does nothing more.
     *
     * @param participant the participant
     * @return the channel to the participant
     * @throws IllegalArgumentException if the participant is the session's own
     * @throws IllegalStateException    if the overlay is closed or the session holds the most channels it allows
     */
    @Override
    public @NotNull ParticipantChannel addParticipant(@NotNull LinkParticipant participant) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The overlay of {0} is closed.", this.getParticipant());
        }

        ParticipantChannel existing = this.channels.get(participant);

        if (existing != null && existing.getState() != ChannelState.CLOSED) {
            return existing;
        }

        ParticipantChannel channel = this.session.openChannel(participant);

        this.channels.put(participant, channel);
        this.updateSnapshot();

        return channel;
    }

    /**
     * Keeps a participant: adds it ({@link #addParticipant}), and from then on the overlay opens a new channel to it whenever its channel
     * closes, at each {@link BeaconLinkSession#poll()} and at most once per {@value #REOPEN_INTERVAL_MILLIS} ms, until the participant is
     * released ({@link #releaseParticipant}) or removed. Keeping a participant again does nothing more.
     *
     * @param participant the participant
     * @return the channel to the participant
     * @throws IllegalArgumentException if the participant is the session's own
     * @throws IllegalStateException    if the overlay is closed or the session holds the most channels it allows
     */
    @Override
    public @NotNull ParticipantChannel keepParticipant(@NotNull LinkParticipant participant) {
        ParticipantChannel existing = this.channels.get(participant);
        ParticipantChannel channel = this.addParticipant(participant);

        if (channel != existing || !this.keptOpenMillis.containsKey(participant)) {
            this.keptOpenMillis.put(participant, this.clock.getEpochMillis());
        }

        return channel;
    }

    /**
     * Releases a kept participant: the overlay no longer reopens its channel, which stays until it closes or the participant is removed.
     * Releasing a participant that is not kept does nothing.
     *
     * @param participant the participant
     */
    @Override
    public void releaseParticipant(@NotNull LinkParticipant participant) {
        this.keptOpenMillis.remove(participant);
    }

    /**
     * Removes a participant and closes its channel; a kept participant is released. Removing a participant that was not added does nothing.
     *
     * @param participant the participant
     */
    @Override
    public void removeParticipant(@NotNull LinkParticipant participant) {
        this.keptOpenMillis.remove(participant);

        ParticipantChannel channel = this.channels.remove(participant);

        if (channel != null) {
            channel.close();
            this.updateSnapshot();
        }
    }

    /**
     * Opens a port: the link sends datagrams of the port to the added participants and receives theirs. A datagram to a participant whose
     * channel is not open is lost; a datagram is at most the link's maximum length, a channel's payload less the port number. Closing the
     * link closes the port.
     *
     * @param port the port number, {@code 0} to {@value DatagramPorts#MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the overlay is closed
     */
    @Override
    public @NotNull DatagramLink<@NotNull LinkParticipant> openPort(int port) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The overlay of {0} is closed.", this.getParticipant());
        }

        return this.ports.open(port);
    }

    /**
     * Maintains the overlay at the session's poll, after the channels' own work: opens a new channel to every kept participant whose channel
     * closed, once {@value #REOPEN_INTERVAL_MILLIS} ms passed since its channel was opened last. A reopen the session cannot take now (it
     * holds the most channels it allows) is tried again after the interval.
     */
    public void maintain() {
        if (this.closed || this.keptOpenMillis.isEmpty()) {
            return;
        }

        long nowMillis = this.clock.getEpochMillis();

        for (Map.Entry<LinkParticipant, Long> kept : this.keptOpenMillis.entrySet()) {
            LinkParticipant participant = kept.getKey();
            ParticipantChannel channel = this.channels.get(participant);

            if (channel != null && channel.getState() != ChannelState.CLOSED || nowMillis - kept.getValue() < REOPEN_INTERVAL_MILLIS) {
                continue;
            }

            ChannelFailure failure = channel == null ? null : channel.getFailure();

            kept.setValue(nowMillis);

            try {
                this.channels.put(participant, this.session.openChannel(participant));
                this.updateSnapshot();
                LOGGER.info("BEACON.LINK: reopened the channel to {0} ({1})", participant, failure == null ? "closed" : failure);
            } catch (IllegalStateException exception) {
                LOGGER.exception(LogLevel.WARNING, exception, "Failed to reopen the channel to {0}.", participant);
            }
        }
    }

    private void updateSnapshot() {
        this.channelSnapshot = this.channels.values().toArray(ParticipantChannel[]::new);
    }

    /**
     * Closes the overlay: its ports and the channels of its participants. Calling it again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        IgnoreException.execute(
                this.ports::close
        );

        for (ParticipantChannel channel : List.copyOf(this.channels.values())) {
            channel.close();
        }

        this.channels.clear();
        this.keptOpenMillis.clear();
        this.updateSnapshot();
    }
}

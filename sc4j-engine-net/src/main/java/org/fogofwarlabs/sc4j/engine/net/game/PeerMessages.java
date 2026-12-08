package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.reliable.MessageFraming;
import org.fogofwarlabs.sc4j.net.reliable.ReliablePort;
import org.fogofwarlabs.sc4j.net.reliable.ReliableStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;

/**
 * Carries reliable byte messages between the participants of a running game: a message goes to one, several or every other participant
 * ({@link #send}, {@link #sendToAll}) and arrives once, whole and in the sender's order. A message travels on a channel
 * ({@value #MAXIMUM_CHANNEL} at most): the channels below {@value #FIRST_GAME_CHANNEL} are the engine's (such as {@link StartBarrier#CHANNEL}),
 * a game's own messages, such as its chat, use the others. Every channel keeps its received messages until they are taken ({@link #receive}).
 * <p>
 * The messages run on the network's message port ({@link GameNetwork#MESSAGE_PORT}) over one {@link ReliableStream} to every other participant
 * of the start's routes, opened by both ends without a handshake; the streams have no timeout, so the messages never drop a participant
 * themselves. A participant is departed once it left ({@link #leave()}), closed its messages, or this machine removed it ({@link #removePeer}),
 * for example after the game's session dropped it; a departed participant receives nothing more.
 * <p>
 * Wire format: every message is framed by {@link MessageFraming}; its first byte is its type, a message (1) then carries its channel (one
 * byte) and its bytes, a leave (2) nothing more. A malformed message is ignored.
 * <p>
 * The messages are not thread-safe; their owner polls them ({@link #poll()}) and closes them.
 *
 * @param <A> the type of the network's addresses
 */
public final class PeerMessages<A> implements Closeable {
    /**
     * The longest message, in bytes.
     */
    public static final int MAXIMUM_MESSAGE_LENGTH = 0xFFFF;
    /**
     * The highest channel.
     */
    public static final int MAXIMUM_CHANNEL = 0xFF;
    /**
     * The first channel of a game's own messages; the channels below it are the engine's.
     */
    public static final int FIRST_GAME_CHANNEL = 0x10;

    private static final int MESSAGE = 1;
    private static final int LEAVE = 2;
    private static final int MESSAGE_HEADER_LENGTH = 2;

    private static final @NotNull Logger LOGGER = Logger.of(PeerMessages.class);

    /**
     * Holds the stream to one other participant and the reading side of its framing.
     */
    private static final class Remote<A> {
        private final @NotNull LockstepPeer peer;
        private final @NotNull ReliableStream<A> stream;
        private final @NotNull MessageFraming framing;

        private boolean departed;

        private Remote(@NotNull LockstepPeer peer, @NotNull ReliableStream<A> stream) {
            this.peer    = peer;
            this.stream  = stream;
            this.framing = new MessageFraming(MAXIMUM_MESSAGE_LENGTH + MESSAGE_HEADER_LENGTH);

            this.departed = false;
        }
    }

    /**
     * Creates a {@link PeerMessages} instance of a started game on the network's message port ({@link GameNetwork#MESSAGE_PORT}), its
     * datagrams tagged with the room key if the start has one ({@link NetworkGameStart#createAuthenticatedLink}).
     *
     * @param <A>     the type of the network's addresses
     * @param network the network, whose message port the messages open and close
     * @param clock   the clock of the resends
     * @param start   the started game, with the participants' routes and the local participant
     * @return the created {@link PeerMessages} instance
     * @throws IllegalStateException    if the message port is open already or the network is closed
     * @throws IllegalArgumentException if the local participant has no route or two participants share an address; the port is closed again
     */
    public static <A> @NotNull PeerMessages<A> open(@NotNull GameNetwork<A> network, @NotNull NetworkClock clock,
                                                    @NotNull NetworkGameStart<A> start) {
        DatagramLink<A> link = start.createAuthenticatedLink(network.openPort(GameNetwork.MESSAGE_PORT), GameNetwork.MESSAGE_PORT);

        try {
            return new PeerMessages<>(link, clock, start.getRoutes(), start.getLocalPeer());
        } catch (RuntimeException exception) {
            IgnoreException.execute(
                    link::close
            );

            throw exception;
        }
    }


    private final @NotNull ReliablePort<A> port;
    private final @NotNull MessageFraming framing;

    private final @NotNull LockstepPeer localPeer;
    private final @NotNull List<@NotNull LockstepPeer> peers;
    private final @NotNull Map<@NotNull LockstepPeer, @NotNull Remote<A>> remotes;

    private final @NotNull Map<@NotNull Integer, @NotNull ArrayDeque<@NotNull PeerMessage>> received;

    private boolean left;
    private boolean closed;

    /**
     * Creates a {@link PeerMessages} instance over a link and opens a stream to every other participant.
     *
     * @param link      the link of the messages, such as the network's message port, which the messages own and close
     * @param clock     the clock of the resends
     * @param routes    the participants' addresses on the network in execution order, the local one included
     * @param localPeer the local participant
     * @throws IllegalArgumentException if the local participant has no route or two participants share an address
     */
    public PeerMessages(@NotNull DatagramLink<A> link, @NotNull NetworkClock clock,
                        @NotNull List<@NotNull PeerRoute<A>> routes, @NotNull LockstepPeer localPeer) {
        Set<A> addresses = new HashSet<>();
        boolean routed = false;

        for (PeerRoute<A> route : routes) {
            routed |= route.getPeer() == localPeer;

            if (!addresses.add(route.getAddress())) {
                throw Exceptions.newIllegalArgumentException("Two participants share the address {0}.", route.getAddress());
            }
        }

        if (!routed) {
            throw Exceptions.newIllegalArgumentException("The local participant {0} has no route.", localPeer);
        }

        this.port    = new ReliablePort<>(link, clock, false, ReliableStream.NO_TIMEOUT);
        this.framing = new MessageFraming(MAXIMUM_MESSAGE_LENGTH + MESSAGE_HEADER_LENGTH);

        this.localPeer = localPeer;
        this.peers     = new ArrayList<>(routes.size());
        this.remotes   = new LinkedHashMap<>();

        this.received = new HashMap<>();

        this.left   = false;
        this.closed = false;

        for (PeerRoute<A> route : routes) {
            LockstepPeer peer = route.getPeer();

            this.peers.add(peer);

            if (peer != localPeer) {
                this.remotes.put(peer, new Remote<>(peer, this.port.connect(route.getAddress())));
            }
        }
    }

    /**
     * @return the local participant
     */
    public @NotNull LockstepPeer getLocalPeer() {
        return this.localPeer;
    }

    /**
     * @return every participant in execution order, the local one included
     */
    public @NotNull List<@NotNull LockstepPeer> getPeers() {
        return Collections.unmodifiableList(this.peers);
    }

    /**
     * Tests whether a participant departed: it left, closed its messages or was removed; the local participant once it left.
     *
     * @param peer the participant
     * @return {@code true} if the participant departed, {@code false} otherwise
     * @throws IllegalArgumentException if the peer is no participant
     */
    public boolean isDeparted(@NotNull LockstepPeer peer) {
        if (peer == this.localPeer) {
            return this.left;
        }

        return this.requireRemote(peer).departed;
    }

    /**
     * @return {@code true} if this machine left ({@link #leave()}), {@code false} otherwise
     */
    public boolean isLeft() {
        return this.left;
    }

    /**
     * @return {@code true} if this machine left and every other participant took its leave or departed, {@code false} otherwise
     */
    public boolean isDepartureComplete() {
        if (!this.left) {
            return false;
        }

        for (Remote<A> remote : this.remotes.values()) {
            if (!remote.departed && !remote.stream.isClosed() && !remote.stream.isFlushed()) {
                return false;
            }
        }

        return true;
    }

    private @NotNull Remote<A> requireRemote(@NotNull LockstepPeer peer) {
        Remote<A> remote = this.remotes.get(peer);

        if (remote == null) {
            throw Exceptions.newIllegalArgumentException("The peer {0} is no other participant.", peer);
        }

        return remote;
    }


    /**
     * Sends a message to chosen participants; it goes out at the next poll. The local participant and the departed ones receive nothing.
     *
     * @param channel    the channel, {@code 0} to {@value #MAXIMUM_CHANNEL}
     * @param message    the message bytes, at most {@value #MAXIMUM_MESSAGE_LENGTH}
     * @param recipients the participants that receive the message
     * @throws IllegalArgumentException if the channel is out of range, the message is too long or a recipient is no participant
     * @throws IllegalStateException    if this machine left or the messages are closed
     */
    public void send(int channel, byte @NotNull [] message, @NotNull Collection<@NotNull LockstepPeer> recipients) {
        byte[] framed = this.createMessage(channel, message);
        Set<Remote<A>> targets = new LinkedHashSet<>();

        for (LockstepPeer recipient : recipients) {
            if (recipient != this.localPeer) {
                targets.add(this.requireRemote(recipient));
            }
        }

        for (Remote<A> target : targets) {
            if (!target.departed) {
                this.framing.write(target.stream, framed);
            }
        }
    }

    /**
     * Sends a message to every other participant that did not depart; it goes out at the next poll.
     *
     * @param channel the channel, {@code 0} to {@value #MAXIMUM_CHANNEL}
     * @param message the message bytes, at most {@value #MAXIMUM_MESSAGE_LENGTH}
     * @throws IllegalArgumentException if the channel is out of range or the message is too long
     * @throws IllegalStateException    if this machine left or the messages are closed
     */
    public void sendToAll(int channel, byte @NotNull [] message) {
        this.send(channel, message, this.remotes.keySet());
    }

    private byte @NotNull [] createMessage(int channel, byte @NotNull [] message) {
        if (this.left || this.closed) {
            throw Exceptions.newIllegalStateException("The messages are left or closed.");
        }

        if (channel < 0 || channel > MAXIMUM_CHANNEL) {
            throw Exceptions.newIllegalArgumentException("Invalid channel: {0}", channel);
        }

        if (message.length > MAXIMUM_MESSAGE_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A message has at most {0} bytes, not {1}.", MAXIMUM_MESSAGE_LENGTH, message.length);
        }

        return ByteBuffer.allocate(MESSAGE_HEADER_LENGTH + message.length).put((byte) MESSAGE).put((byte) channel).put(message).array();
    }

    /**
     * Takes the next received message of a channel.
     *
     * @param channel the channel
     * @return the message, or {@code null} if the channel holds none
     */
    public @Nullable PeerMessage receive(int channel) {
        ArrayDeque<PeerMessage> messages = this.received.get(channel);

        return messages == null ? null : messages.pollFirst();
    }

    /**
     * Sends what is due and takes every arrived message: a message joins its channel, a leave departs its sender, and a participant whose
     * stream closed departs once its arrived messages were taken. A participant whose stream cannot be read is removed.
     *
     * @throws IOException           if the link fails
     * @throws IllegalStateException if the messages are closed
     */
    public void poll() throws IOException {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The messages are closed.");
        }

        this.port.poll();

        for (Remote<A> remote : this.remotes.values()) {
            if (!remote.departed) {
                this.readMessages(remote);
            }
        }
    }

    private void readMessages(@NotNull Remote<A> remote) {
        try {
            byte[] message = remote.framing.read(remote.stream);

            while (message != null && !remote.departed) {
                this.handleMessage(remote, message);
                message = remote.framing.read(remote.stream);
            }
        } catch (IOException exception) {
            LOGGER.warning("MESSAGES: the stream of {0} cannot be read: {1}", remote.peer, exception.getMessage());
            this.depart(remote);

            return;
        }

        if (remote.stream.isClosed()) {
            remote.departed = true;
        }
    }

    private void handleMessage(@NotNull Remote<A> remote, byte @NotNull [] message) {
        int type = message.length == 0 ? 0 : Byte.toUnsignedInt(message[0]);

        if (type == MESSAGE && message.length >= MESSAGE_HEADER_LENGTH) {
            int channel = Byte.toUnsignedInt(message[1]);
            byte[] bytes = Arrays.copyOfRange(message, MESSAGE_HEADER_LENGTH, message.length);

            this.received.computeIfAbsent(channel, ignored -> new ArrayDeque<>()).addLast(new PeerMessage(remote.peer, channel, bytes));
        } else if (type == LEAVE && message.length == 1) {
            this.depart(remote);
        } else {
            LOGGER.warning("MESSAGES: a malformed message of {0} is ignored.", remote.peer);
        }
    }

    /**
     * Leaves the messages: every other participant that did not depart is told, and the polls keep sending until each took the leave
     * ({@link #isDepartureComplete()}). Leaving again does nothing.
     *
     * @throws IllegalStateException if the messages are closed
     */
    public void leave() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The messages are closed.");
        }

        if (this.left) {
            return;
        }

        byte[] leave = {(byte) LEAVE};

        for (Remote<A> remote : this.remotes.values()) {
            if (!remote.departed) {
                this.framing.write(remote.stream, leave);
            }
        }

        this.left = true;
    }

    /**
     * Removes a participant, for example one the game's session dropped or that the game stopped waiting for: it departs, and its stream closes
     * and tells it; the message port answers every later datagram of the participant with the close until it took it ({@link ReliablePort}).
     * Removing a departed participant does nothing more.
     *
     * @param peer the participant
     * @throws IllegalArgumentException if the peer is the local participant or no participant
     */
    public void removePeer(@NotNull LockstepPeer peer) {
        this.depart(this.requireRemote(peer));
    }

    private void depart(@NotNull Remote<A> remote) {
        remote.departed = true;
        remote.stream.close();
    }

    /**
     * Closes every stream (the other participants are told) and the link. Calling it again does nothing.
     *
     * @throws IOException if the link cannot be closed
     */
    @Override
    public void close() throws IOException {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.received.clear();
        this.port.close();
    }
}

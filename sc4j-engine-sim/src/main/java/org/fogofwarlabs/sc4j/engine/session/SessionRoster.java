package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the participants of a network game on this machine in execution order, the order in which every machine runs their inputs, and which
 * of them is the local one. A session keeps its per-participant state by a participant's index in this order ({@link #indexOf}).
 * <p>
 * A roster is immutable.
 */
public final class SessionRoster {
    private static final int NO_INDEX = -1;

    /**
     * Creates a {@link SessionRoster} instance of peers in execution order, each playing the player at the same position of a list.
     *
     * @param peers     the peers in execution order
     * @param players   the player each peer plays, {@code null} for an observer, in the peers' order
     * @param localPeer the local participant's peer
     * @return the created {@link SessionRoster} instance
     * @throws IllegalArgumentException if the lists differ in size, a peer takes part twice or the local peer takes no part
     */
    public static @NotNull SessionRoster of(@NotNull List<@NotNull LockstepPeer> peers, @NotNull List<@Nullable Player> players,
                                            @NotNull LockstepPeer localPeer) {
        if (peers.size() != players.size()) {
            throw Exceptions.newIllegalArgumentException("{0} peers do not match {1} players.", peers.size(), players.size());
        }

        List<Participant> participants = new ArrayList<>(peers.size());

        for (int index = 0; index < peers.size(); index++) {
            participants.add(new Participant(peers.get(index), players.get(index)));
        }

        return new SessionRoster(participants, localPeer);
    }


    private final @NotNull List<@NotNull Participant> participants;
    private final @NotNull List<@NotNull LockstepPeer> peers;
    private final int @NotNull [] indexByNumber;

    private final int localIndex;

    /**
     * Creates a {@link SessionRoster} instance.
     *
     * @param participants the participants in execution order; copied
     * @param localPeer    the local participant's peer
     * @throws IllegalArgumentException if there is no participant, a peer takes part twice or the local peer takes no part
     */
    public SessionRoster(@NotNull List<@NotNull Participant> participants, @NotNull LockstepPeer localPeer) {
        if (participants.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A session roster needs a participant.");
        }

        int largestNumber = 0;

        for (Participant participant : participants) {
            largestNumber = Math.max(largestNumber, participant.getPeer().getNumber());
        }

        List<LockstepPeer> participantPeers = new ArrayList<>(participants.size());
        int[] indices = new int[largestNumber + 1];

        Arrays.fill(indices, NO_INDEX);

        for (int index = 0; index < participants.size(); index++) {
            LockstepPeer peer = participants.get(index).getPeer();

            if (indices[peer.getNumber()] != NO_INDEX) {
                throw Exceptions.newIllegalArgumentException("{0} takes part twice.", peer);
            }

            indices[peer.getNumber()] = index;
            participantPeers.add(peer);
        }

        int local = localPeer.getNumber() < indices.length ? indices[localPeer.getNumber()] : NO_INDEX;

        if (local == NO_INDEX || participantPeers.get(local) != localPeer) {
            throw Exceptions.newIllegalArgumentException("{0} takes no part in the session of {1} participants.", localPeer, participants.size());
        }

        this.participants  = List.copyOf(participants);
        this.peers         = List.copyOf(participantPeers);
        this.indexByNumber = indices;

        this.localIndex = local;
    }

    /**
     * @return the participants in execution order
     */
    public @NotNull List<@NotNull Participant> getParticipants() {
        return this.participants;
    }

    /**
     * @return the participants' peers in execution order
     */
    public @NotNull List<@NotNull LockstepPeer> getPeers() {
        return this.peers;
    }

    /**
     * @return the number of participants
     */
    public int getCount() {
        return this.participants.size();
    }

    /**
     * Returns a participant by its index in execution order.
     *
     * @param index the index, from {@code 0} to below {@link #getCount()}
     * @return the participant
     * @throws IndexOutOfBoundsException if the index is outside the roster
     */
    public @NotNull Participant getParticipant(int index) {
        return this.participants.get(index);
    }

    /**
     * @return the local participant
     */
    public @NotNull Participant getLocal() {
        return this.participants.get(this.localIndex);
    }

    /**
     * @return the local participant's index in execution order
     */
    public int getLocalIndex() {
        return this.localIndex;
    }

    /**
     * Returns the index of a participant's peer in execution order.
     *
     * @param peer the peer
     * @return the index, or {@code -1} if the peer takes no part
     */
    public int indexOf(@NotNull LockstepPeer peer) {
        int number = peer.getNumber();
        int index = number < this.indexByNumber.length ? this.indexByNumber[number] : NO_INDEX;

        return index != NO_INDEX && this.peers.get(index) == peer ? index : NO_INDEX;
    }

    /**
     * Returns the participant of a peer.
     *
     * @param peer the peer
     * @return the participant, or {@code null} if the peer takes no part
     */
    public @Nullable Participant find(@NotNull LockstepPeer peer) {
        int index = this.indexOf(peer);

        return index == NO_INDEX ? null : this.participants.get(index);
    }

    /**
     * Returns the player a peer plays.
     *
     * @param peer the peer
     * @return the player of this machine's game the peer plays, or {@code null} for an observer or a peer that takes no part
     */
    public @Nullable Player getPlayer(@NotNull LockstepPeer peer) {
        Participant participant = this.find(peer);

        return participant == null ? null : participant.getPlayer();
    }


    /**
     * @return the participants and the local one, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "SessionRoster[" + this.participants + ", local " + this.getLocal().getPeer() + "]";
    }
}

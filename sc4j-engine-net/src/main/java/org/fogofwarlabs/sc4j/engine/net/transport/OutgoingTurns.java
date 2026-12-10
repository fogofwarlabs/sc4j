package org.fogofwarlabs.sc4j.engine.net.transport;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds the local turns a {@link DatagramLockstepTransport} sent and not every remaining participant acknowledged yet, in a ring of slots the
 * transport reuses, with each participant's acknowledgement and the time each turn was last sent to it.
 */
final class OutgoingTurns {
    /**
     * The send time of a turn never sent to a participant.
     */
    static final long NEVER = Long.MIN_VALUE;

    private static final int INITIAL_CAPACITY = 16;

    /**
     * Holds one sent local turn: its bytes and, per participant, when it was last sent and whether it was sent again.
     */
    static final class Slot {
        private byte @NotNull [] bytes;
        private int length;

        private final long @NotNull [] sentTimes;
        private final boolean @NotNull [] resent;

        private Slot(int participantCount) {
            this.bytes  = new byte[0];
            this.length = 0;

            this.sentTimes = new long[participantCount];
            this.resent    = new boolean[participantCount];
        }

        byte @NotNull [] getBytes() {
            return this.bytes;
        }

        int getLength() {
            return this.length;
        }

        long getSentTime(int participant) {
            return this.sentTimes[participant];
        }

        boolean isResent(int participant) {
            return this.resent[participant];
        }


        /**
         * Notes that the turn went to a participant now; a turn sent before is marked as sent again.
         */
        void markSent(int participant, long now) {
            this.resent[participant]    = this.sentTimes[participant] != NEVER;
            this.sentTimes[participant] = now;
        }

        private void set(byte @NotNull [] turn, int length) {
            if (this.bytes.length < length) {
                this.bytes = new byte[Math.max(length, this.bytes.length * 2)];
            }

            System.arraycopy(turn, 0, this.bytes, 0, length);
            this.length = length;

            Arrays.fill(this.sentTimes, NEVER);
            Arrays.fill(this.resent, false);
        }
    }

    private final int participantCount;

    private @NotNull Slot @NotNull [] slots;
    private int first;
    private int sent;

    private final int @NotNull [] acknowledged;

    OutgoingTurns(int participantCount) {
        this.participantCount = participantCount;

        this.slots = this.createSlots(INITIAL_CAPACITY);
        this.first = 0;
        this.sent  = 0;

        this.acknowledged = new int[participantCount];
    }

    /**
     * @return the sequence number of the oldest turn still held
     */
    int getFirst() {
        return this.first;
    }

    /**
     * @return the local turns sent so far
     */
    int getSent() {
        return this.sent;
    }

    /**
     * @param participant the index of a participant
     * @return how many local turns the participant acknowledged to hold without gap
     */
    int getAcknowledged(int participant) {
        return this.acknowledged[participant];
    }

    void setAcknowledged(int participant, int turns) {
        this.acknowledged[participant] = turns;
    }

    /**
     * @param sequence the sequence number of a held turn, from {@link #getFirst()} to below {@link #getSent()}
     * @return the slot of the turn
     */
    @NotNull Slot get(int sequence) {
        return this.slots[sequence & (this.slots.length - 1)];
    }


    /**
     * Adds the next local turn: a copy of its bytes in the next slot.
     *
     * @param turn   the bytes holding the turn
     * @param length the length of the turn
     * @return the turn's slot
     */
    @NotNull Slot add(byte @NotNull [] turn, int length) {
        if (this.sent - this.first == this.slots.length) {
            this.grow();
        }

        Slot slot = this.get(this.sent);

        slot.set(turn, length);
        this.sent++;

        return slot;
    }

    /**
     * Forgets the turns every remaining participant acknowledged.
     *
     * @param acknowledgedByAll the turns every remaining participant holds
     */
    void forget(int acknowledgedByAll) {
        this.first = Math.max(this.first, Math.min(acknowledgedByAll, this.sent));
    }

    private void grow() {
        Slot[] grown = new Slot[this.slots.length * 2];

        for (int sequence = this.first; sequence < this.sent; sequence++) {
            grown[sequence & (grown.length - 1)] = this.get(sequence);
        }

        this.slots = this.fillEmpty(grown);
    }

    private @NotNull Slot @NotNull [] createSlots(int capacity) {
        return this.fillEmpty(new Slot[capacity]);
    }

    private @NotNull Slot @NotNull [] fillEmpty(@Nullable Slot @NotNull [] slots) {
        for (int index = 0; index < slots.length; index++) {
            if (slots[index] == null) {
                slots[index] = new Slot(this.participantCount);
            }
        }

        return slots;
    }
}

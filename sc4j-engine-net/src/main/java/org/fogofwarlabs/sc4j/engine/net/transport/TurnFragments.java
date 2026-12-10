package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.engine.lockstep.TurnBarrier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Reassembles the turns of the other participants that a {@link DatagramLockstepTransport} receives in fragments: a turn of one fragment goes
 * to the barrier at once in an array of the barrier's ({@link TurnBarrier#obtainTurnArray}), a longer turn once all its fragments arrived.
 */
final class TurnFragments {
    /**
     * Collects the fragments of one turn until all of them arrived.
     */
    private static final class Reassembly {
        private final byte @NotNull [] @Nullable [] fragments;
        private int missing;
        private int length;

        private Reassembly(int fragmentCount) {
            this.fragments = new byte[fragmentCount][];
            this.missing   = fragmentCount;
            this.length    = 0;
        }
    }

    /**
     * Returns how many fragments a turn takes.
     *
     * @param turnLength     the length of the turn
     * @param fragmentLength the most turn bytes one fragment carries
     * @return the fragment count, at least {@code 1}
     */
    static int countFragments(int turnLength, int fragmentLength) {
        return Math.max(1, (turnLength + fragmentLength - 1) / fragmentLength);
    }


    private final @NotNull List<@NotNull TreeMap<@NotNull Integer, @NotNull Reassembly>> partialTurns;

    TurnFragments(int participantCount) {
        this.partialTurns = new ArrayList<>(participantCount);

        for (int index = 0; index < participantCount; index++) {
            this.partialTurns.add(new TreeMap<>());
        }
    }

    /**
     * Takes a fragment of a participant's turn that the barrier expects ({@link TurnBarrier#isExpected}).
     *
     * @param barrier       the barrier that takes the complete turn
     * @param owner         the index of the participant whose turn it is
     * @param sequence      the sequence number of the turn
     * @param fragment      the fragment index
     * @param fragmentCount the fragment count of the turn
     * @param bytes         the fragment's bytes, from the buffer's position to its limit
     */
    void add(@NotNull TurnBarrier barrier, int owner, int sequence, int fragment, int fragmentCount, @NotNull ByteBuffer bytes) {
        if (fragmentCount == 1) {
            byte[] turn = barrier.obtainTurnArray(owner, bytes.remaining());

            bytes.get(turn);
            barrier.addTurn(owner, sequence, turn);

            return;
        }

        TreeMap<Integer, Reassembly> partial = this.partialTurns.get(owner);
        Reassembly reassembly = partial.get(sequence);

        if (reassembly == null) {
            reassembly = new Reassembly(fragmentCount);
            partial.put(sequence, reassembly);
        } else if (reassembly.fragments.length != fragmentCount) {
            return;
        }

        if (reassembly.fragments[fragment] != null) {
            return;
        }

        byte[] part = new byte[bytes.remaining()];

        bytes.get(part);
        reassembly.fragments[fragment] = part;
                                         reassembly.length += part.length;
        reassembly.missing--;

        if (reassembly.missing > 0) {
            return;
        }

        byte[] turn = barrier.obtainTurnArray(owner, reassembly.length);
        int offset = 0;

        for (byte[] completed : reassembly.fragments) {
            System.arraycopy(completed, 0, turn, offset, completed.length);
            offset += completed.length;
        }

        partial.remove(sequence);
        barrier.addTurn(owner, sequence, turn);
    }
}

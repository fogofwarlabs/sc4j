package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Carries the messages of the drop agreement of a {@link TurnBarrier} to the other participants: drop reports and relayed turns of a dropped
 * participant. The receiver's barrier takes them ({@link TurnBarrier#takeDropReport}, {@link TurnBarrier#addTurn}). A message may be lost; the
 * barrier sends it again. Participants are named by their index in execution order.
 */
public interface DropMessenger {
    /**
     * Sends a drop report.
     *
     * @param receiver the index of the receiving participant
     * @param dropped  the index of the dropped participant
     * @param report   the report, valid only during the call
     */
    void sendDropReport(int receiver, int dropped, @NotNull DropReport report);

    /**
     * Relays one turn of a dropped participant that the receiver misses.
     *
     * @param receiver the index of the receiving participant
     * @param owner    the index of the dropped participant
     * @param sequence the sequence number of the turn
     * @param turn     the turn bytes, valid only during the call
     */
    void relayTurn(int receiver, int owner, int sequence, byte @NotNull [] turn);
}

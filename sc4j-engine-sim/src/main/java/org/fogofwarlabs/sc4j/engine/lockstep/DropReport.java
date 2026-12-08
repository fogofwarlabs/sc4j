package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

import java.util.BitSet;

/**
 * Holds what one machine reports about a dropped participant in the drop agreement of a {@link TurnBarrier}: how many of the participant's
 * turns it holds without gap, its drop count (the turns it held when it dropped the participant, fixed from then on), the agreed last turn
 * once it knows it, the departure it knows (a departure notice that reached it makes it {@link DepartureKind#LEFT}) and its departed set: the
 * participants it knows to have left or been dropped, by their index in execution order. A carrier reuses one report for every message it
 * reads or writes.
 */
public final class DropReport {
    /**
     * The last turn count of a report whose sender did not agree it yet.
     */
    public static final int NOT_AGREED = -1;

    private int heldTurns;
    private int dropCount;
    private int lastTurns;

    private @NotNull DepartureKind kind;
    private @NotNull DepartureReason reason;

    private final @NotNull BitSet departedSet;

    /**
     * Creates a {@link DropReport} instance of a dropped participant without turns and without departed set.
     */
    public DropReport() {
        this.heldTurns = 0;
        this.dropCount = 0;
        this.lastTurns = NOT_AGREED;

        this.kind   = DepartureKind.DROPPED;
        this.reason = DepartureReason.NONE;

        this.departedSet = new BitSet();
    }

    /**
     * @return the number of the dropped participant's turns the sender holds without gap
     */
    public int getHeldTurns() {
        return this.heldTurns;
    }

    /**
     * @return the sender's drop count: the turns it held when it dropped the participant
     */
    public int getDropCount() {
        return this.dropCount;
    }

    /**
     * @return the agreed number of the participant's turns every machine runs, or {@link #NOT_AGREED}
     */
    public int getLastTurns() {
        return this.lastTurns;
    }

    /**
     * @return the departure the sender knows: {@link DepartureKind#LEFT} if the participant's departure notice reached it
     */
    public @NotNull DepartureKind getKind() {
        return this.kind;
    }

    /**
     * @return the reason of a participant that left, or {@link DepartureReason#NONE}
     */
    public @NotNull DepartureReason getReason() {
        return this.reason;
    }

    /**
     * @return the sender's departed set by participant index, the report's own set: {@link #set} clears it
     */
    public @NotNull BitSet getDepartedSet() {
        return this.departedSet;
    }

    /**
     * Sets the report's values and clears its departed set.
     *
     * @param heldTurns the number of the dropped participant's turns the sender holds without gap
     * @param dropCount the sender's drop count
     * @param lastTurns the agreed last turn count, or {@link #NOT_AGREED}
     * @param kind      the departure the sender knows
     * @param reason    the reason of a participant that left, or {@link DepartureReason#NONE}
     */
    public void set(int heldTurns, int dropCount, int lastTurns, @NotNull DepartureKind kind, @NotNull DepartureReason reason) {
        this.heldTurns = heldTurns;
        this.dropCount = dropCount;
        this.lastTurns = lastTurns;

        this.kind   = kind;
        this.reason = reason;

        this.departedSet.clear();
    }


    /**
     * @return the report's values, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "DropReport[held " + this.heldTurns + ", drop count " + this.dropCount + ", last " + this.lastTurns + ", " + this.kind + " (" +
               this.reason + "), departed " + this.departedSet + "]";
    }
}

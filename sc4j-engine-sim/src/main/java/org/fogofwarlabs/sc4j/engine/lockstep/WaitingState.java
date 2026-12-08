package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Tells whom the all-turns barrier of a lockstep transport awaits ({@link LockstepTransport#getWaitingState()}): the awaited and overdue
 * participants, the state of the connection to each of them and, per overdue participant, the time until a person may drop it and until it is
 * dropped by itself. A client presents it (a waiting dialog), and a person may drop the overdue participants it allows
 * ({@link LockstepTransport#dropWaitingPeers()}). The engine standard is {@link WaitingPeers}; a transport with a waiting rule of its own
 * implements the interface.
 * <p>
 * The countdowns follow the state's {@link WaitPolicy}, which may hold them; by default it never holds ({@link WaitPolicy#NEVER_HOLDS}).
 * <p>
 * The waiting state is not part of the simulation: a drop changes the game only through the transport's departure, which every machine takes
 * at the same turn step.
 */
public interface WaitingState {
    /**
     * The countdown that does not run.
     */
    long NO_COUNTDOWN = -1L;

    /**
     * @return {@code true} if the barrier awaits a participant, {@code false} otherwise
     */
    boolean isWaiting();

    /**
     * @return the awaited participants in the order they were first awaited
     */
    @NotNull List<@NotNull LockstepPeer> getAwaitedPeers();

    /**
     * @return the awaited participants that are overdue, in the order they were first awaited
     */
    @NotNull List<@NotNull LockstepPeer> getOverduePeers();

    /**
     * Returns the time until a person may drop a participant ({@link #requestDrop}).
     *
     * @param peer an awaited participant
     * @return the time in milliseconds, {@code 0} while a person may drop it, or {@link #NO_COUNTDOWN} while it is not overdue or a person may not
     *         drop it
     */
    long getDropRequestCountdownMillis(@NotNull LockstepPeer peer);

    /**
     * Returns the time until a participant is dropped by itself.
     *
     * @param peer an awaited participant
     * @return the time in milliseconds, {@code 0} or more, or {@link #NO_COUNTDOWN} while it is not overdue or is not dropped by itself in its
     *         current connection state
     */
    long getDropCountdownMillis(@NotNull LockstepPeer peer);

    /**
     * @param peer an awaited participant
     * @return {@code true} if a person may drop the participant now, {@code false} otherwise
     * @implSpec Checks that the drop request countdown is {@code 0} ({@link #getDropRequestCountdownMillis}).
     */
    default boolean canRequestDrop(@NotNull LockstepPeer peer) {
        return this.getDropRequestCountdownMillis(peer) == 0L;
    }

    /**
     * Returns the countdown of the wait: the least next time over the overdue participants. The next time of a participant is its drop request
     * countdown while it runs, else its drop countdown, else {@code 0}.
     *
     * @return the time in milliseconds, {@code 0} or more, or {@link #NO_COUNTDOWN} while no participant is overdue
     * @implSpec Computes it from {@link #getOverduePeers()}, {@link #getDropRequestCountdownMillis} and {@link #getDropCountdownMillis}.
     */
    default long getCountdownMillis() {
        long countdown = NO_COUNTDOWN;

        for (LockstepPeer peer : this.getOverduePeers()) {
            long dropRequestCountdown = this.getDropRequestCountdownMillis(peer);
            long next = dropRequestCountdown > 0L ? dropRequestCountdown : Math.max(this.getDropCountdownMillis(peer), 0L);

            countdown = countdown == NO_COUNTDOWN ? next : Math.min(countdown, next);
        }

        return countdown;
    }

    /**
     * @param peer an awaited participant
     * @return the state of the connection to the participant, {@link ConnectionState#CONNECTED} for a transport that cannot tell
     */
    @NotNull ConnectionState getConnectionState(@NotNull LockstepPeer peer);

    /**
     * @return the policy that may hold the countdowns
     */
    @NotNull WaitPolicy getWaitPolicy();

    /**
     * Sets the policy that may hold the countdowns, from the next update of the state on.
     *
     * @param policy the policy
     */
    void setWaitPolicy(@NotNull WaitPolicy policy);


    /**
     * Requests the drop of an overdue participant on a person's request; the transport drops it at its next receive.
     *
     * @param peer the participant
     * @return {@code true} if the participant will be dropped, {@code false} if a person may not drop it now ({@link #canRequestDrop})
     */
    boolean requestDrop(@NotNull LockstepPeer peer);
}

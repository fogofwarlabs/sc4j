package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Holds the named stages the participants of a game pass together before its first tick, such as a ready step: every participant reports a
 * stage itself ({@link #report}), the report goes to every other participant over {@link PeerMessages} on the channel {@value #CHANNEL}, and a
 * stage is passed on a machine once every participant that did not depart reported it ({@link #isPassed}). A departed participant no longer
 * holds a stage.
 * <p>
 * The barrier never drops a participant itself: it tells whom a stage awaits ({@link #getAwaitedPeers}) and how long this machine waits
 * ({@link #getWaitingMillis}); a game that stops waiting removes the overdue participants ({@link PeerMessages#removePeer}).
 * <p>
 * Wire format: a report is a message of the stage's name in UTF-8, at most {@value #MAXIMUM_STAGE_LENGTH} bytes. A malformed report is ignored.
 * <p>
 * The barrier is not thread-safe; its owner polls it ({@link #poll()}) after polling the messages.
 */
public final class StartBarrier {
    /**
     * The channel of the reports.
     */
    public static final int CHANNEL = 1;
    /**
     * The longest name of a stage, in UTF-8 bytes.
     */
    public static final int MAXIMUM_STAGE_LENGTH = 0xFF;

    private static final long NOT_REPORTED = -1L;

    private static final @NotNull Logger LOGGER = Logger.of(StartBarrier.class);

    /**
     * Holds the participants that reported one stage and when this machine reported it.
     */
    private static final class Stage {
        private final @NotNull Set<@NotNull LockstepPeer> reported;

        private long reportedMillis;

        private Stage() {
            this.reported = new HashSet<>();

            this.reportedMillis = NOT_REPORTED;
        }
    }

    private final @NotNull PeerMessages<?> messages;
    private final @NotNull NetworkClock clock;

    private final @NotNull Map<@NotNull String, @NotNull Stage> stages;

    /**
     * Creates a {@link StartBarrier} instance without reported stages.
     *
     * @param messages the messages of the game, which carry the reports on the channel {@value #CHANNEL}
     * @param clock    the clock of the waiting time
     */
    public StartBarrier(@NotNull PeerMessages<?> messages, @NotNull NetworkClock clock) {
        this.messages = messages;
        this.clock    = clock;

        this.stages = new HashMap<>();
    }

    /**
     * @return the messages that carry the reports
     */
    public @NotNull PeerMessages<?> getMessages() {
        return this.messages;
    }

    /**
     * Tests whether this machine reported a stage.
     *
     * @param stage the stage's name
     * @return {@code true} if this machine reported the stage, {@code false} otherwise
     */
    public boolean isReported(@NotNull String stage) {
        Stage found = this.stages.get(stage);

        return found != null && found.reportedMillis != NOT_REPORTED;
    }

    /**
     * Tests whether every participant that did not depart reported a stage, this machine included.
     *
     * @param stage the stage's name
     * @return {@code true} if the stage is passed, {@code false} otherwise
     */
    public boolean isPassed(@NotNull String stage) {
        return this.isReported(stage) && this.getAwaitedPeers(stage).isEmpty();
    }

    /**
     * Returns the participants a stage awaits: every participant that did not depart and did not report it, this machine included before it
     * reported it.
     *
     * @param stage the stage's name
     * @return the awaited participants in execution order
     */
    public @NotNull List<@NotNull LockstepPeer> getAwaitedPeers(@NotNull String stage) {
        Stage found = this.stages.get(stage);
        List<LockstepPeer> awaited = new ArrayList<>();

        for (LockstepPeer peer : this.messages.getPeers()) {
            boolean reported = found != null && found.reported.contains(peer);

            if (!reported && !this.messages.isDeparted(peer)) {
                awaited.add(peer);
            }
        }

        return awaited;
    }

    /**
     * Returns how long this machine waits at a stage: the time since it reported the stage.
     *
     * @param stage the stage's name
     * @return the time since this machine reported the stage in milliseconds of the clock, or {@code -1} before it reported it
     */
    public long getWaitingMillis(@NotNull String stage) {
        Stage found = this.stages.get(stage);

        if (found == null || found.reportedMillis == NOT_REPORTED) {
            return NOT_REPORTED;
        }

        return this.clock.getMillis() - found.reportedMillis;
    }


    /**
     * Reports a stage of this machine to every other participant; it goes out at the messages' next poll. Reporting a stage again does nothing.
     *
     * @param stage the stage's name
     * @throws IllegalArgumentException if the name is empty or longer than {@value #MAXIMUM_STAGE_LENGTH} UTF-8 bytes
     * @throws IllegalStateException    if this machine left or the messages are closed
     */
    public void report(@NotNull String stage) {
        byte[] name = stage.getBytes(StandardCharsets.UTF_8);

        if (name.length == 0 || name.length > MAXIMUM_STAGE_LENGTH) {
            throw Exceptions.newIllegalArgumentException("Invalid stage name: {0}", stage);
        }

        if (this.isReported(stage)) {
            return;
        }

        this.messages.sendToAll(CHANNEL, name);

        Stage reported = this.stages.computeIfAbsent(stage, ignored -> new Stage());

        reported.reported.add(this.messages.getLocalPeer());
        reported.reportedMillis = this.clock.getMillis();
    }

    /**
     * Takes every report the messages received.
     */
    public void poll() {
        PeerMessage message = this.messages.receive(CHANNEL);

        while (message != null) {
            byte[] name = message.getBytes();

            if (name.length == 0 || name.length > MAXIMUM_STAGE_LENGTH) {
                LOGGER.warning("MESSAGES: a malformed stage report of {0} is ignored.", message.getSender());
            } else {
                this.stages.computeIfAbsent(new String(name, StandardCharsets.UTF_8), ignored -> new Stage()).reported.add(message.getSender());
            }

            message = this.messages.receive(CHANNEL);
        }
    }
}

package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.SyncMismatch;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Supplier;

/**
 * Receives the ticks, desyncs, departures and ends of the games. A tick is sent to the script code when it is reported. The others are stored in the
 * order of their reports until {@link GameDomain#sendEvents()} sends them, and the last end is available after that ({@link #describeLastEnd()}).
 */
final class GameEvents implements GameStageListener {
    private static final @NotNull String TICK_EVENT = "tick";
    private static final @NotNull String DESYNCED_EVENT = "desynced";
    private static final @NotNull String DEPARTED_EVENT = "departed";
    private static final @NotNull String ENDED_EVENT = "ended";

    /**
     * Holds the name and the values of a reported event that was not sent. The name is the same in the domain {@code Game} and in the script code.
     */
    static final class PendingEvent {
        private final @NotNull String name;
        private final @NotNull Supplier<@NotNull Map<@NotNull String, @Nullable Object>> values;

        private PendingEvent(@NotNull String name, @NotNull Supplier<@NotNull Map<@NotNull String, @Nullable Object>> values) {
            this.name   = name;
            this.values = values;
        }

        /**
         * @return the name of the event
         */
        @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the current values of the event by name
         */
        @NotNull Map<@NotNull String, @Nullable Object> describe() {
            return this.values.get();
        }
    }

    /**
     * Holds an end and the number of ticks that its game ran.
     */
    private static final class ReportedEnd {
        private final @NotNull SimulationEnd end;
        private int tick;

        private ReportedEnd(@NotNull SimulationEnd end, int tick) {
            this.end  = end;
            this.tick = tick;
        }
    }

    /**
     * Describes an end for an event, the state and the result of an advance.
     *
     * @param end  the end
     * @param tick the number of ticks the game ran
     * @return the values {@code reason}, {@code message}, {@code tick} and {@code details}
     */
    static @NotNull Map<@NotNull String, @Nullable Object> describeEnd(@NotNull SimulationEnd end, int tick) {
        Map<String, Object> described = new LinkedHashMap<>();

        described.put("reason", end.getReason());
        described.put("message", end.getMessage());
        described.put("tick", tick);
        described.put("details", end.getDetails());

        return described;
    }


    private final @NotNull GameStage stage;
    private final @NotNull ControlConsole console;

    private final @NotNull List<@NotNull PendingEvent> pendingEvents;
    private @Nullable ReportedEnd lastEnd;

    /**
     * Creates a {@link GameEvents} instance without events.
     *
     * @param stage   the stage of the client
     * @param console the console whose script code receives the ticks
     */
    GameEvents(@NotNull GameStage stage, @NotNull ControlConsole console) {
        this.stage   = stage;
        this.console = console;

        this.pendingEvents = new ArrayList<>();
        this.lastEnd       = null;
    }


    /**
     * Called after each tick of the shown game, including the ticks of a replay's seek and ticks that run again after a restore. One update can run
     * several ticks.
     *
     * @param tick the number of ticks the game ran, this one included ({@link GameStage#getTick})
     */
    @Override
    public void onTick(int tick) {
        ReportedEnd last = this.lastEnd;

        // An end that is reported during a tick has the tick count before that tick.
        if (last != null && this.stage.findEnd() == last.end) {
            last.tick = tick;
        }

        this.console.sendEvent(TICK_EVENT, tick);
    }

    /**
     * Called for each desync that the shown network game detects ({@link NetworkEvents#onDesynced}).
     *
     * @param mismatch    what was checked and did not match
     * @param tick        the tick about to run when the sync value was checked
     * @param desyncCount the number of desyncs of the game so far, this one included
     */
    @Override
    public void onDesynced(@NotNull SyncMismatch mismatch, int tick, int desyncCount) {
        Map<String, Object> values = this.describeParticipant(mismatch.getPeer(), tick);

        values.put("message", mismatch.getDescription());
        values.put("count", desyncCount);

        this.pendingEvents.add(new PendingEvent(DESYNCED_EVENT, () -> values));
    }

    /**
     * Called once for each other participant of the shown network game that departed ({@link NetworkEvents#onDeparted}). The departure of the local
     * participant is not reported.
     *
     * @param departure the departure
     * @param tick      the tick about to run, the same on every machine
     */
    @Override
    public void onDeparted(@NotNull PeerDeparture departure, int tick) {
        Map<String, Object> values = this.describeParticipant(departure.getPeer(), tick);

        values.put("kind", departure.getKind().name().toLowerCase(Locale.ROOT));
        values.put("reason", departure.getReason().getCode());

        this.pendingEvents.add(new PendingEvent(DEPARTED_EVENT, () -> values));
    }

    /**
     * Called exactly once for each game that ended: for the first end of a shown game, or for an end passed to {@link GameStage#end} while no game
     * is shown. A replay that went back before its end can end again, which is another call. During the call
     * {@link GameStage#findEnd} returns the end and {@link GameStage#getTick} the number of ticks of that game. {@link GameStage#findSession}
     * returns its session if the game is still shown.
     * <p>
     * If {@link GameStage#end} is called during a tick, this call can precede the {@link #onTick} call of that tick. For a game that was shown and
     * left while a scene opened, the call follows {@link #onLeft} when the result of the opening is known ({@link GameStage#beginOpening}).
     *
     * @param end the end
     */
    @Override
    public void onEnded(@NotNull SimulationEnd end) {
        ReportedEnd reported = new ReportedEnd(end, this.stage.getTick());

        this.lastEnd = reported;
        this.pendingEvents.add(new PendingEvent(ENDED_EVENT, () -> describeEnd(reported.end, reported.tick)));
    }

    /**
     * Removes the stored events that were not sent.
     *
     * @return the events in the order of their reports
     */
    @NotNull List<@NotNull PendingEvent> removePendingEvents() {
        List<PendingEvent> removed = List.copyOf(this.pendingEvents);

        this.pendingEvents.clear();

        return removed;
    }

    /**
     * @return the last end as {@link #describeEnd} describes it, or {@code null} if no game ended
     */
    @Nullable Map<@NotNull String, @Nullable Object> describeLastEnd() {
        ReportedEnd reported = this.lastEnd;

        return reported != null ? describeEnd(reported.end, reported.tick) : null;
    }

    /**
     * Describes the participant of an event: {@code tick} and, if the participant plays a player and the session has a status, {@code player}, the
     * index of the player.
     */
    private @NotNull Map<@NotNull String, @Nullable Object> describeParticipant(@NotNull LockstepPeer peer, int tick) {
        GameSession session = this.stage.findSession();
        SessionStatus status = session != null ? session.findNetworkStatus() : null;
        Player player = status != null ? status.getRoster().findPlayer(peer) : null;
        Map<String, Object> values = new LinkedHashMap<>();

        values.put("tick", tick);

        if (player != null) {
            values.put("player", player.getIndex());
        }

        return values;
    }
}

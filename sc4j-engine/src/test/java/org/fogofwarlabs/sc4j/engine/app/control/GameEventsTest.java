package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.script.WasmtimeTestResources;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * Tests the ends, desyncs and departures that {@link GameEvents} stores and describes.
 */
final class GameEventsTest {
    private static final int TICKS = 6;
    private static final int REASON_CODE = 7;

    private final @NotNull GameStage stage;
    private final @NotNull GameEvents events;

    GameEventsTest() {
        ScriptInspector inspector = new ScriptInspector("Test inspector", WasmtimeTestResources.getWork());

        this.stage  = new GameStage();
        this.events = new GameEvents(this.stage, new ControlConsole(inspector, WasmtimeTestResources.getWork()));

        this.stage.addListener(this.events);
    }

    @Test
    void an_end_during_a_tick_has_the_tick_count_after_the_tick() {
        SimulationEnd end = new SimulationEnd.Builder("own").build();

        this.stage.end(end);
        this.events.onTick(TICKS);

        Map<String, Object> described = GameEvents.describeEnd(end, TICKS);

        Assertions.assertEquals(described, this.events.describeLastEnd());

        this.stage.end(new SimulationEnd.Builder("next").build());
        this.events.onTick(TICKS + 1);

        List<GameEvents.PendingEvent> pending = this.events.removePendingEvents();

        Assertions.assertEquals(List.of("ended", "ended"), pending.stream().map(GameEvents.PendingEvent::getName).toList());
        Assertions.assertEquals(described, pending.getFirst().describe(), "a tick after the next end does not change the first one");
        Assertions.assertEquals(List.of(), this.events.removePendingEvents());
        Assertions.assertEquals(pending.getLast().describe(), this.events.describeLastEnd());
    }

    @Test
    void every_desync_and_departure_is_stored_without_a_player_when_the_session_has_no_status() {
        LockstepPeer peer = new LockstepPeer(3);
        SyncMismatch mismatch = SyncMismatch.ofNoLocalValue(peer, 4, 1L);

        this.events.onDesynced(mismatch, TICKS, 1);
        this.events.onDesynced(mismatch, TICKS + 1, 2);
        this.events.onDeparted(new PeerDeparture(peer, DepartureKind.DROPPED, DepartureReason.of(REASON_CODE)), TICKS + 2);

        List<GameEvents.PendingEvent> pending = this.events.removePendingEvents();

        Assertions.assertEquals(List.of("desynced", "desynced", "departed"), pending.stream().map(GameEvents.PendingEvent::getName).toList());
        Assertions.assertEquals(List.of(Map.of("tick", TICKS, "message", mismatch.getDescription(), "count", 1),
                                        Map.of("tick", TICKS + 1, "message", mismatch.getDescription(), "count", 2),
                                        Map.of("tick", TICKS + 2, "kind", "dropped", "reason", REASON_CODE)),
                                pending.stream().map(GameEvents.PendingEvent::describe).toList());
    }
}

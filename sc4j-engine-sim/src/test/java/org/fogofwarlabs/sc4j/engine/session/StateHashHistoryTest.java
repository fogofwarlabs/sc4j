package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurnWriter;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the history of this machine's state hashes: each recorded hash keeps the breakdown captured at the last run of its tick.
 */
final class StateHashHistoryTest {
    private static final int HASH_INTERVAL = 4;
    private static final int HASH_CAPACITY = 4;
    private static final int HISTORY_CAPACITY = 2;
    private static final long SEED = 0x5eed_2026L;
    private static final long OTHER_HASH = 0x0123_4567_89AB_CDEFL;

    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);
    private static final int MARKER_CAPACITY = 4;

    private static @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .setSeed(SEED)
                .build();
        GameDefinition definition = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                                .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                                                .build();

        return Game.create(definition, setup);
    }

    private static void runTicks(@NotNull Simulation simulation, int count) {
        for (int index = 0; index < count; index++) {
            simulation.tick();
        }
    }

    @Test
    void attach_should_keep_each_recorded_hash_with_the_breakdown_of_its_tick() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        LockstepPeer local = new LockstepPeer(0);
        Player player = new Player(0);
        SessionRoster roster = SessionRoster.of(List.of(local), List.of(player), local);
        HashExchange hashes = new HashExchange(roster, HashSchedule.every(HASH_INTERVAL), HASH_CAPACITY, new CommandTurnWriter(player), null);
        StateHashHistory history = new StateHashHistory(HISTORY_CAPACITY);

        history.attach(simulation, hashes);
        runTicks(simulation, HASH_INTERVAL);

        long hash = game.computeSharedStateHash();

        runTicks(simulation, 1);
        hashes.record(HASH_INTERVAL, hash, HASH_INTERVAL + 1);

        List<StateHashHistory.Entry> entries = history.getEntries();
        StateHashBreakdown breakdown = entries.getFirst().findBreakdown();

        Assertions.assertEquals(1, entries.size());
        Assertions.assertEquals(HASH_INTERVAL, entries.getFirst().getTick());
        Assertions.assertEquals(hash, entries.getFirst().getHash());
        Assertions.assertNotNull(breakdown, "the run of the hash tick captured its breakdown");
        Assertions.assertEquals(hash, breakdown.getStateHash(), "the breakdown is of the state before the tick's commands");

        history.record(game, HASH_INTERVAL + 2, OTHER_HASH);
        runTicks(simulation, HASH_INTERVAL - 1);

        hash = game.computeSharedStateHash();

        runTicks(simulation, 1);
        hashes.record(2 * HASH_INTERVAL, hash, 2 * HASH_INTERVAL + 1);

        entries = history.getEntries();

        Assertions.assertEquals(List.of(HASH_INTERVAL + 2, 2 * HASH_INTERVAL), entries.stream().map(StateHashHistory.Entry::getTick).toList(),
                                "the oldest hash gives way, the rest stay oldest first");
        Assertions.assertNull(entries.getFirst().findBreakdown(), "a tick without a captured breakdown keeps none");
        Assertions.assertNotNull(entries.getLast().findBreakdown());
    }

    @Test
    void capture_breakdown_should_replace_an_earlier_capture_of_the_same_tick() {
        Game game = createGame();
        StateHashHistory history = new StateHashHistory(HISTORY_CAPACITY);

        history.captureBreakdown(game);
        Assertions.assertNotNull(game.claimAllocator(MARKER_KIND).allocate());
        history.captureBreakdown(game);
        history.record(game, 0, game.computeSharedStateHash());

        StateHashBreakdown breakdown = history.getEntries().getFirst().findBreakdown();

        Assertions.assertNotNull(breakdown);
        Assertions.assertEquals(game.computeSharedStateHash(), breakdown.getStateHash(), "the last capture of the tick is kept");
        Assertions.assertThrows(IllegalArgumentException.class, () -> new StateHashHistory(0));
    }

    @Test
    void record_should_take_the_breakdown_of_the_current_state_when_the_game_is_at_the_tick() {
        Game game = createGame();
        StateHashHistory history = new StateHashHistory(HISTORY_CAPACITY);
        long hash = game.computeSharedStateHash();

        history.record(game, 0, hash);
        history.captureBreakdown(game);
        Assertions.assertNotNull(game.claimAllocator(MARKER_KIND).allocate());
        history.record(game, 0, OTHER_HASH);

        List<StateHashHistory.Entry> entries = history.getEntries();
        StateHashBreakdown first = entries.getFirst().findBreakdown();
        StateHashBreakdown last = entries.getLast().findBreakdown();

        Assertions.assertNotNull(first);
        Assertions.assertNotNull(last);
        Assertions.assertEquals(hash, first.getStateHash());
        Assertions.assertNotEquals(hash, last.getStateHash());
        Assertions.assertEquals(game.computeSharedStateHash(), last.getStateHash(), "a recorded tick captures no breakdown");
    }
}

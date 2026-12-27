package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the local action journal replays the actions kept after the restored position once, before their ticks, and keeps no action
 * made inside a tick or a replay.
 */
final class LocalActionJournalTest {
    private static final int FIRST_SELECTION = 1;
    private static final int SECOND_SELECTION = 2;
    private static final int THIRD_SELECTION = 3;
    private static final int TICK_SELECTION = 9;

    private static final int CAPTURE_TICK = 2;
    private static final int THIRD_ACTION_TICK = 4;
    private static final int TICK_COUNT = 6;

    private static final @NotNull SystemKey<SelectionSystem> KEY = SystemKey.of("selection", SelectionSystem.class);

    /**
     * Holds a local selection, changed through the game's local action journal, and logs every applied change with the game's tick.
     */
    private static final class SelectionSystem implements GameSystem, LocalSnapshotContributor {
        private @Nullable Game game;

        int selection;

        private final @NotNull List<@NotNull String> log;

        private SelectionSystem() {
            this.game = null;

            this.selection = 0;

            this.log = new ArrayList<>();
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game = game;

            game.addStateContributor(KEY.getName(), this, StateScope.LOCAL);
        }

        private void select(int value) {
            Game current = this.game;

            Assertions.assertNotNull(current);

            current.getLocalActions().run(() -> {
                this.selection = value;
                this.log.add(value + " at " + current.getTick());
            });
        }

        @Override
        public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.selection);
        }

        @Override
        public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.selection = reader.readInt();
        }
    }

    private static @NotNull Game createGame() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        GameDefinition definition = scenario.createDefinition().useSystem(KEY, context -> new SelectionSystem()).build();

        return Game.create(definition, scenario.createSetup(LockstepGameScenario.SEED));
    }

    /**
     * Runs ticks up to a tick.
     */
    private static void runTo(@NotNull Simulation simulation, int tick) {
        while (simulation.getTick() < tick) {
            simulation.tick();
        }
    }

    /**
     * Runs the first course: the first selection before tick {@value #CAPTURE_TICK}, the capture, the second selection before the same tick and
     * the third before tick {@value #THIRD_ACTION_TICK}, up to tick {@value #TICK_COUNT}.
     */
    private static void runFirstCourse(@NotNull Simulation simulation, @NotNull SelectionSystem system, @NotNull StateSnapshotBuffer snapshot) {
        runTo(simulation, CAPTURE_TICK);
        system.select(FIRST_SELECTION);
        snapshot.capture(simulation.getGame(), true);
        system.select(SECOND_SELECTION);
        runTo(simulation, THIRD_ACTION_TICK);
        system.select(THIRD_SELECTION);
        runTo(simulation, TICK_COUNT);
    }

    @Test
    void restore_replays_the_actions_after_the_restored_position_once() throws IOException {
        Game game = createGame();
        SelectionSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        LocalActionJournal journal = game.getLocalActions();

        runFirstCourse(simulation, system, snapshot);
        system.log.clear();
        simulation.restore(snapshot, false);

        Assertions.assertEquals(FIRST_SELECTION, system.selection, "the local section holds the selection at the capture");
        Assertions.assertEquals(1L, journal.getPosition());
        Assertions.assertEquals(2, journal.getPendingCount());

        runTo(simulation, CAPTURE_TICK + 1);

        Assertions.assertEquals(List.of("2 at 2"), system.log, "the pending action of the restored tick runs before the tick");
        Assertions.assertEquals(SECOND_SELECTION, system.selection);

        runTo(simulation, TICK_COUNT);

        Assertions.assertEquals(List.of("2 at 2", "3 at 4"), system.log, "each pending action runs once, before its tick");
        Assertions.assertEquals(THIRD_SELECTION, system.selection);
        Assertions.assertEquals(3L, journal.getPosition());
        Assertions.assertEquals(0, journal.getPendingCount());
    }

    @Test
    void actions_before_the_position_are_not_replayed() throws IOException {
        Game game = createGame();
        SelectionSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        runFirstCourse(simulation, system, snapshot);
        system.log.clear();
        simulation.restore(snapshot, false);
        runTo(simulation, TICK_COUNT);
        simulation.restore(snapshot, false);
        runTo(simulation, TICK_COUNT);

        Assertions.assertEquals(List.of("2 at 2", "3 at 4", "2 at 2", "3 at 4"), system.log,
                                "the action the snapshot holds applied never runs again");
    }

    @Test
    void action_inside_a_tick_is_applied_and_not_kept() throws IOException {
        Game game = createGame();
        SelectionSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        LocalActionJournal journal = game.getLocalActions();
        List<Boolean> running = new ArrayList<>();

        simulation.addTickListener((ranGame, tick) -> {
            if (tick == THIRD_ACTION_TICK) {
                running.add(journal.isRunning());
                system.select(TICK_SELECTION);
            }
        });
        runFirstCourse(simulation, system, snapshot);

        Assertions.assertEquals(List.of(true), running);
        Assertions.assertEquals(TICK_SELECTION, system.selection, "the action inside the tick is applied");
        Assertions.assertEquals(3, journal.getActionCount(), "only the actions between ticks are kept");
        Assertions.assertFalse(journal.isRunning(), "the run ended with the tick");

        system.log.clear();
        simulation.restore(snapshot, false);
        runTo(simulation, TICK_COUNT);

        Assertions.assertEquals(List.of("2 at 2", "3 at 4", "9 at 5"), system.log, "the run again makes the tick's action again");
        Assertions.assertEquals(3, journal.getActionCount());
    }

    @Test
    void replayed_action_is_not_kept_again() throws IOException {
        Game game = createGame();
        SelectionSystem system = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        LocalActionJournal journal = game.getLocalActions();
        List<Boolean> replaying = new ArrayList<>();

        runTo(simulation, CAPTURE_TICK);
        snapshot.capture(game, true);
        journal.run(() -> {
            replaying.add(journal.isReplaying());
            system.select(SECOND_SELECTION);
        });
        runTo(simulation, TICK_COUNT);
        simulation.restore(snapshot, false);
        runTo(simulation, TICK_COUNT);

        Assertions.assertEquals(List.of(false, true), replaying, "the second time the journal replays the action");
        Assertions.assertEquals(List.of("2 at 2", "2 at 2"), system.log, "the nested action is applied only, both times");
        Assertions.assertEquals(1, journal.getActionCount(), "neither the nested action nor the replay is kept");
        Assertions.assertEquals(1L, journal.getPosition());

        simulation.confirm(TICK_COUNT);

        Assertions.assertEquals(0, journal.getActionCount(), "a confirm drops the applied actions below it");
        Assertions.assertEquals(1L, journal.getPosition());
    }
}

package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Tests that a {@link Simulation} runs the commands of its inputs at each tick, in input order and submission order, before the game time
 * advances; that its recorder hears each recorded tick once at the command point; and that its listeners, periodic hashes and effect journal
 * follow its setup ticks, ticks and restores.
 */
final class SimulationTest {
    private static final int TICK_COUNT = 4;
    private static final int SECOND_PLAYER_PERIOD = 2;
    private static final int RESTORED_TICK = 2;

    /**
     * A test command type: a note with an int value; it logs every executed note with its game time and player.
     */
    private static final class NoteType implements CommandType<Integer> {
        private final @NotNull List<String> log;

        private NoteType(@NotNull List<String> log) {
            this.log = log;
        }

        @Override
        public int getId() {
            return 0;
        }

        @Override
        public @NotNull Integer read(@NotNull CommandInput input) throws IOException {
            return input.readInt();
        }

        @Override
        public void write(@NotNull Integer command, @NotNull CommandOutput output) {
            output.writeInt(command);
        }

        @Override
        public void execute(@NotNull Game game, @NotNull Player player, @NotNull Integer command) {
            this.log.add(game.getClock().getGameTime() + " " + player.getIndex() + " " + command);
        }
    }

    /**
     * Recorded notes of player 0 by tick.
     */
    private static final class RecordedNotes implements TickInputs {
        private final @NotNull NoteType type;
        private final @NotNull Map<Integer, List<Integer>> notes;

        private RecordedNotes(@NotNull NoteType type, @NotNull Map<Integer, List<Integer>> notes) {
            this.type  = type;
            this.notes = notes;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            for (Integer note : this.notes.getOrDefault(tick, List.of())) {
                sink.submit(game.getPlayer(0), this.type, note);
            }
        }
    }

    /**
     * Player 1 submits the tick number on every second tick.
     */
    private static final class PeriodicNotes implements TickInputs {
        private final @NotNull NoteType type;

        private PeriodicNotes(@NotNull NoteType type) {
            this.type = type;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            if (tick % SECOND_PLAYER_PERIOD == 0) {
                sink.submit(game.getPlayer(1), this.type, tick);
            }
        }
    }

    /**
     * Logs every recorded tick with its hash and every recorded command.
     */
    private static final class LoggingRecorder implements TickRecorder {
        private final @NotNull List<String> log;

        private LoggingRecorder(@NotNull List<String> log) {
            this.log = log;
        }

        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
            this.log.add("tick " + tick + " " + tickHash.getAsLong());
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.log.add("command " + player.getIndex() + " " + command);
        }

        @Override
        public <C> void recordSessionCommand(int tick, @Nullable Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.log.add("session " + tick + " " + (player != null ? player.getIndex() : "-") + " " + command);
        }
    }

    private static @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                .build();

        return Game.create(new GameDefinition.Builder().build(), setup);
    }


    @Test
    void tick_should_run_the_inputs_in_order_before_the_game_time_advances() {
        List<String> log = new ArrayList<>();
        NoteType type = new NoteType(log);
        CompositeTickInputs inputs = new CompositeTickInputs(List.of(new RecordedNotes(type, Map.of(0, List.of(7, 8), 2, List.of(9))),
                                                                     new PeriodicNotes(type)));
        Simulation simulation = new Simulation(createGame(), inputs);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of("0 0 7", "0 0 8", "0 1 0", "2 0 9", "2 1 2"), log);
        Assertions.assertEquals(TICK_COUNT, simulation.getTick());
        Assertions.assertEquals(2, inputs.getInputs().size());
    }

    @Test
    void a_simulation_without_inputs_runs_its_setup_ticks_then_takes_its_inputs_once_before_its_first_tick() {
        List<String> log = new ArrayList<>();
        NoteType type = new NoteType(log);
        RecordedNotes inputs = new RecordedNotes(type, Map.of(0, List.of(3)));
        Simulation simulation = new Simulation(createGame());

        simulation.setupTick();
        simulation.setupTick();
        simulation.setInputs(inputs);

        Assertions.assertFalse(simulation.isStarted());
        Assertions.assertThrows(IllegalStateException.class, () -> simulation.setInputs(inputs), "the inputs are bound once");

        simulation.tick();

        Assertions.assertEquals(List.of("0 0 3"), log);
        Assertions.assertSame(inputs, simulation.getInputs());
        Assertions.assertTrue(simulation.isStarted());
        Assertions.assertThrows(IllegalStateException.class, simulation::setupTick, "no setup tick after a regular tick");
        Assertions.assertThrows(IllegalStateException.class, () -> new Simulation(createGame(), inputs).setInputs(TickInputs.NONE),
                                "a simulation created with inputs keeps them");

        Simulation started = new Simulation(createGame());

        started.tick();

        Assertions.assertThrows(IllegalStateException.class, () -> started.setInputs(inputs), "no inputs after a regular tick");
    }

    @Test
    void the_recorder_should_hear_each_recorded_tick_once_at_its_command_point() {
        List<String> notes = new ArrayList<>();
        List<String> recorded = new ArrayList<>();
        NoteType type = new NoteType(notes);
        RecordedNotes inputs = new RecordedNotes(type, Map.of(0, List.of(5), 1, List.of(6)));
        Simulation simulation = new Simulation(createGame(), inputs);
        long firstHash = simulation.computeTickHash();

        simulation.setRecorder(new LoggingRecorder(recorded));
        simulation.tick();

        long secondHash = simulation.computeTickHash();

        simulation.tickUnrecorded();
        simulation.recordTick(1, () -> secondHash, inputs);

        Assertions.assertEquals(List.of("tick 0 " + firstHash, "command 0 5", "tick 1 " + secondHash, "command 0 6"), recorded);
        Assertions.assertEquals(List.of("0 0 5", "1 0 6"), notes);
    }

    @Test
    void the_recorder_should_hear_session_commands_at_the_next_tick_without_the_game_running_them() {
        List<String> notes = new ArrayList<>();
        List<String> recorded = new ArrayList<>();
        NoteType type = new NoteType(notes);
        Simulation simulation = new Simulation(createGame());
        Player second = simulation.getGame().getPlayer(1);
        long firstHash = simulation.computeTickHash();

        simulation.recordSessionCommand(second, type, 1);
        simulation.setRecorder(new LoggingRecorder(recorded));
        simulation.tick();

        long secondHash = simulation.computeTickHash();

        simulation.recordSessionCommand(second, type, 2);
        simulation.recordSessionCommand(null, type, 3);

        Assertions.assertEquals(List.of("tick 0 " + firstHash, "session 1 1 2", "session 1 - 3"), recorded);
        Assertions.assertTrue(notes.isEmpty(), "the game runs no session command");
        Assertions.assertEquals(secondHash, simulation.computeTickHash());
    }

    @Test
    void listeners_and_the_effect_journal_should_follow_ticks_restores_and_confirmations() throws IOException {
        Simulation simulation = new Simulation(createGame());
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        List<String> log = new ArrayList<>();
        List<Integer> hashTicks = new ArrayList<>();
        int[] played = new int[1];

        simulation.addTickListener(new TickListener() {
            @Override
            public void onTick(@NotNull Game game, int tick) {
                log.add("tick " + tick);
                simulation.getEffects().submit(tick, "source", "kind", () -> played[0]++);
            }

            @Override
            public void onRestore(@NotNull Game game, int tick) {
                log.add("restore " + tick);
            }
        });
        simulation.setHashListener((tick, hash) -> hashTicks.add(tick), HashSchedule.EVERY_TICK);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            if (tick == RESTORED_TICK) {
                snapshot.capture(simulation.getGame(), true);
            }

            simulation.tick();
        }

        simulation.restore(snapshot, false);
        simulation.tick();
        simulation.confirm(simulation.getTick());

        Assertions.assertEquals(0, played[0], "the effects wait for the play step");

        simulation.getEffects().play();

        Assertions.assertEquals(List.of("tick 0", "tick 1", "tick 2", "tick 3", "restore 2", "tick 2"), log);
        Assertions.assertEquals(List.of(1, 2, 3, 2), hashTicks);
        Assertions.assertEquals(TICK_COUNT, played[0], "the effect of the tick that ran again is a duplicate");
        Assertions.assertEquals(1, simulation.getEffects().getSkippedCount());
        Assertions.assertEquals(1, simulation.getEffects().getPendingCount(), "the effect of the unconfirmed tick that did not run again yet");
    }

    @Test
    void setup_tick_should_tell_the_listeners_whose_effects_play_at_the_next_play_step() {
        Simulation simulation = new Simulation(createGame());
        TickEffects effects = simulation.getEffects();
        List<String> log = new ArrayList<>();

        simulation.addTickListener(new TickListener() {
            @Override
            public void onSetupTick(@NotNull Game game) {
                log.add("setup " + game.getClock().getTick());
                effects.submit(TickEffects.SETUP_TICK, "source", "kind", () -> log.add("play setup"));
            }

            @Override
            public void onTick(@NotNull Game game, int tick) {
                log.add("tick " + tick);
                effects.submit(tick, "source", "kind", () -> log.add("play tick " + tick));
            }
        });

        simulation.setupTick();
        simulation.setupTick();

        Assertions.assertEquals(List.of("setup 0", "setup 0"), log, "the effects wait for the play step");
        Assertions.assertEquals(0, effects.getPendingCount(), "the effects of a setup tick are final");
        Assertions.assertEquals(2, effects.play(), "each setup tick's effect plays");

        simulation.tick();
        effects.play();

        Assertions.assertEquals(List.of("setup 0", "setup 0", "play setup", "play setup", "tick 0", "play tick 0"), log);
        Assertions.assertEquals(0, effects.getSkippedCount(), "no effect of a setup tick is a duplicate of the first tick's");
    }
}

package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests a full engine-only game without installed game data: on the skirmish map of the engine map format, two engine default computer players of
 * the two skirmish factions gather, build, train and fight until the annihilation triggers of the map decide the game, while a person's scout gets
 * order commands; the same seed gives the same state hash every tick, and a replay of the recorded commands reproduces the game.
 */
final class SkirmishTest {
    private static final long SEED = 0x5C4A_2026_1104L;
    private static final int FRAME_LIMIT = 60000;

    private static final int COMMAND_ID = 0;
    private static final int SCOUT_SLOT = 3;

    private static final int PATROL_TICK = 40;
    private static final int MOVE_TICK = 3000;
    private static final int RETURN_TICK = 6000;

    private static final int PATROL_X = 600;
    private static final int PATROL_Y = 140;
    private static final int AWAY_X = 200;
    private static final int AWAY_Y = 420;
    private static final int BACK_X = 420;
    private static final int BACK_Y = 120;
    private static final int RETURN_PATROL_X = 120;
    private static final int RETURN_PATROL_Y = 420;

    private static final int NANOSECONDS_PER_MILLISECOND = 1_000_000;

    /**
     * Holds one recorded command: the tick it was submitted before, the issuing player and its encoded payload.
     */
    private static final class RecordedCommand {
        private final int tick;
        private final int playerIndex;
        private final byte @NotNull [] payload;

        private RecordedCommand(int tick, int playerIndex, byte @NotNull [] payload) {
            this.tick        = tick;
            this.playerIndex = playerIndex;
            this.payload     = payload;
        }
    }

    /**
     * Records every command it receives with its tick and passes it on.
     */
    private static final class RecordingSink implements CommandSink {
        private final @NotNull List<@NotNull RecordedCommand> records;
        private final @NotNull CommandOutput output;

        private @Nullable CommandSink target;
        private int tick;

        private RecordingSink(@NotNull List<@NotNull RecordedCommand> records) {
            this.records = records;
            this.output  = new CommandOutput();

            this.target = null;
            this.tick   = 0;
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            CommandSink sink = this.target;

            Assertions.assertNotNull(sink);

            this.output.clear();
            type.write(command, this.output);
            this.records.add(new RecordedCommand(this.tick, player.getIndex(), this.output.toByteArray()));
            sink.submit(player, type, command);
        }
    }

    /**
     * Plays the person of the scout slot: it patrols the scout across the base, later moves it away and back, each as an order command.
     */
    private static final class ScoutInputs implements TickInputs {
        private final @NotNull SkirmishScenario scenario;
        private final @NotNull IssueOrderCommandType commands;
        private final @NotNull RecordingSink recording;

        private ScoutInputs(@NotNull SkirmishScenario scenario, @NotNull IssueOrderCommandType commands, @NotNull RecordingSink recording) {
            this.scenario  = scenario;
            this.commands  = commands;
            this.recording = recording;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            int gameTime = game.getClock().getGameTime();
            Player player = game.getPlayer(SCOUT_SLOT);
            Unit scout = findUnit(game, player);

            this.recording.target = sink;
            this.recording.tick   = gameTime;

            if (scout == null) {
                return;
            }

            if (gameTime == PATROL_TICK) {
                this.recording.submit(player, this.commands,
                                      this.commands.create(game, scout, this.scenario.getPatrol(), OrderTarget.ofPoint(PATROL_X, PATROL_Y), false));
            } else if (gameTime == MOVE_TICK) {
                this.recording.submit(player, this.commands,
                                      this.commands.create(game, scout, this.scenario.getMove(), OrderTarget.ofPoint(AWAY_X, AWAY_Y), false));
                this.recording.submit(player, this.commands,
                                      this.commands.create(game, scout, this.scenario.getMove(), OrderTarget.ofPoint(BACK_X, BACK_Y), true));
            } else if (gameTime == RETURN_TICK) {
                this.recording.submit(player, this.commands,
                                      this.commands.create(game, scout, this.scenario.getPatrol(),
                                                           OrderTarget.ofPoint(RETURN_PATROL_X, RETURN_PATROL_Y), false));
            }
        }
    }

    /**
     * Replays recorded commands at their ticks.
     */
    private static final class RecordedInputs implements TickInputs {
        private final @NotNull List<@NotNull RecordedCommand> records;
        private final @NotNull IssueOrderCommandType commands;

        private int next;

        private RecordedInputs(@NotNull List<@NotNull RecordedCommand> records, @NotNull IssueOrderCommandType commands) {
            this.records  = records;
            this.commands = commands;

            this.next = 0;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            int gameTime = game.getClock().getGameTime();

            while (this.next < this.records.size() && this.records.get(this.next).tick == gameTime) {
                RecordedCommand record = this.records.get(this.next++);

                try {
                    IssueOrderCommand command = this.commands.read(new CommandInput(record.payload));

                    sink.submit(game.getPlayer(record.playerIndex), this.commands, command);
                } catch (IOException exception) {
                    Assertions.fail("A recorded command cannot be read.", exception);
                }
            }
        }
    }

    /**
     * Holds what a run of the game ended with.
     */
    private static final class Outcome {
        private final int ticks;
        private final long finalHash;
        private final long tickHashes;
        private final @NotNull String outcomes;

        private Outcome(int ticks, long finalHash, long tickHashes, @NotNull String outcomes) {
            this.ticks      = ticks;
            this.finalHash  = finalHash;
            this.tickHashes = tickHashes;
            this.outcomes   = outcomes;
        }
    }

    private static @Nullable Unit findUnit(@NotNull Game game, @NotNull Player owner) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == owner) {
                return unit;
            }
        }

        return null;
    }

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull IssueOrderCommandType commands;

    SkirmishTest() {
        this.scenario = new SkirmishScenario();
        this.commands = new IssueOrderCommandType(COMMAND_ID);
    }

    @Test
    void two_computer_players_play_until_one_wins_and_replays_reproduce_the_game() throws IOException {
        List<RecordedCommand> records = new ArrayList<>();
        long start = System.nanoTime();
        Outcome live = this.play(new ScoutInputs(this.scenario, this.commands, new RecordingSink(records)));
        long liveTime = System.nanoTime() - start;
        Outcome again = this.play(new ScoutInputs(this.scenario, this.commands, new RecordingSink(new ArrayList<>())));
        Outcome replay = this.play(new RecordedInputs(records, this.commands));

        System.out.println("skirmish ticks " + live.ticks + ", run time " + liveTime / NANOSECONDS_PER_MILLISECOND + " ms, commands " +
                           records.size() + ", " + live.outcomes + ", final hash " + Long.toHexString(live.finalHash));

        Assertions.assertTrue(live.ticks < FRAME_LIMIT, live.outcomes);
        Assertions.assertTrue(live.outcomes.contains("VICTORY") && live.outcomes.contains("DEFEAT"), live.outcomes);
        Assertions.assertTrue(records.size() >= 3, "the scout orders up to the scout's death: " + records.size());
        Assertions.assertEquals(live.ticks, again.ticks);
        Assertions.assertEquals(live.tickHashes, again.tickHashes);
        Assertions.assertEquals(live.finalHash, again.finalHash);
        Assertions.assertEquals(live.ticks, replay.ticks);
        Assertions.assertEquals(live.tickHashes, replay.tickHashes);
        Assertions.assertEquals(live.finalHash, replay.finalHash);
        Assertions.assertEquals(live.outcomes, replay.outcomes);
    }

    private @NotNull Outcome play(@NotNull TickInputs inputs) throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents.length, contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.of(0), 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.of(1), 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, Team.of(2), 2, null))
                .addPlayer(new PlayerSlot(SCOUT_SLOT, ControllerKind.HUMAN, Team.of(0), 3, null))
                .setSeed(SEED)
                .build();
        Game game = Game.create(this.scenario.createDefinition(map).build(), setup);
        GameOutcome outcome = game.getOutcome();
        Simulation simulation = new Simulation(game, inputs);
        StateHash tickHashes = new StateHash();

        simulation.setHashListener((tick, hash) -> tickHashes.mixLong(hash), HashSchedule.EVERY_TICK);

        while (!outcome.isGameOver() && game.getClock().getGameTime() < FRAME_LIMIT) {
            simulation.tick();
        }

        StringBuilder outcomes = new StringBuilder();

        for (int index = 0; index < game.getPlayerCount(); index++) {
            outcomes.append(index).append('=').append(outcome.getOutcome(game.getPlayer(index))).append(' ');
        }

        Assertions.assertNotEquals(PlayerOutcome.PLAYING, outcome.getOutcome(game.getPlayer(0)), outcomes.toString());

        return new Outcome(game.getClock().getGameTime(), game.computeStateHash(), tickHashes.getValue(), outcomes.toString().trim());
    }
}

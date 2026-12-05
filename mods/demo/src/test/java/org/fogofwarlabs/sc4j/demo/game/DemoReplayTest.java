package org.fogofwarlabs.sc4j.demo.game;

import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the replay round trip of a demo game through the file format contract of the engine replay format: a game of two computer players, in
 * which a person also orders a worker of the first player, or trains and cancels at its town hall, is recorded, written and read again, and its
 * playback reaches every state hash checkpoint, the same state hash after every tick and the same outcome.
 */
final class DemoReplayTest {
    private static final long SEED = 0x5C4A_2026_1108L;

    private static final int TRAIN_TICK = 300;
    private static final int CANCEL_TICK = 310;

    private static final int CHECKPOINT_INTERVAL = 100;

    private static final int @NotNull [] ORDER_TICKS = {200, 201, 900};
    private static final int @NotNull [] TARGETS = {700, 420, 300, 700, 520, 520};

    /**
     * Orders the first worker of the first player to move at the {@link #ORDER_TICKS}, as a person would; the second order is queued.
     */
    private static final class WorkerOrders implements TickInputs {
        private final @NotNull DemoOrders orders;

        private int next;

        private WorkerOrders(@NotNull DemoOrders orders) {
            this.orders = orders;

            this.next = 0;
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            Player player = game.getPlayer(DemoGames.FIRST_SLOT);
            Unit worker = DemoGameScenario.findUnit(game, player, "tiller");

            if (this.next >= ORDER_TICKS.length || game.getClock().getGameTime() != ORDER_TICKS[this.next] || worker == null) {
                return;
            }

            sink.submit(player, this.orders.getOrderCommand(),
                        this.orders.getOrderCommand().create(game, worker, this.orders.getMove(),
                                                             OrderTarget.ofPoint(TARGETS[this.next * 2], TARGETS[this.next * 2 + 1]),
                                                             this.next == 1));
            this.next++;
        }
    }

    @Test
    void a_recorded_game_plays_back_through_the_engine_replay_format_with_the_same_state_every_tick() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoOrders orders = scenario.getContent().getOrders();
            EngineReplayFormat format = new EngineReplayFormat(DemoGameScenario.createIdentity(), orders.getCommands(),
                                                               new GameSetupCodec(scenario.getContent().getFactions(), List.of()));
            Game game = scenario.getGames().createGame(scenario.createSetup(SEED));
            GameRecording recording = format.createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);
            DemoGameScenario.Outcome live = scenario.play(game, List.of(new WorkerOrders(orders)), recording);
            byte[] contents = recording.write();
            EngineReplay replay = format.read(contents);
            DemoGameScenario.Outcome playedBack = scenario.playBack(format.readPlayback(contents));

            Assertions.assertEquals(ORDER_TICKS.length, replay.getCommandCount());
            Assertions.assertEquals(live.getTicks(), replay.getEndTick());
            Assertions.assertEquals((live.getTicks() - 1) / CHECKPOINT_INTERVAL, replay.getCheckpointCount());
            Assertions.assertArrayEquals(contents, format.write(replay));
            DemoGameAssert.assertSameGame(live, playedBack);
        }
    }

    @Test
    void a_recorded_game_with_queue_cancels_plays_back_with_the_same_state_every_tick() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoOrders orders = scenario.getContent().getOrders();
            EngineReplayFormat format = new EngineReplayFormat(DemoGameScenario.createIdentity(), orders.getCommands(),
                                                               new GameSetupCodec(scenario.getContent().getFactions(), List.of()));
            Game game = scenario.getGames().createGame(scenario.createSetup(SEED));
            GameRecording recording = format.createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);
            DemoGameScenario.QueueCommands commands = new DemoGameScenario.QueueCommands(scenario.getContent(), TRAIN_TICK, CANCEL_TICK);
            DemoGameScenario.Outcome live = scenario.play(game, List.of(commands), recording);
            byte[] contents = recording.write();
            EngineReplay replay = format.read(contents);
            DemoGameScenario.Outcome playedBack = scenario.playBack(format.readPlayback(contents));

            Assertions.assertTrue(commands.getCancelCount() > 0, "the queue held entries to cancel");
            Assertions.assertEquals(DemoRules.QUEUE_CAPACITY + 1 + commands.getCancelCount(), replay.getCommandCount(),
                                    "the training and cancel commands");
            DemoGameAssert.assertSameGame(live, playedBack);
        }
    }
}

package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.save.EngineSave;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests replay playback through the engine replay format and the engine replay player: a recorded skirmish game played back from its file reaches the
 * recorded state hash every tick without checkpoint mismatch, a seek forward, back and to the end reaches the recorded state hash of its tick, also
 * through the nearest kept snapshot of a thinned timeline, a game that differs from the recording is reported at every checkpoint, the replay one
 * peer of a two-peer lockstep game recorded reaches both peers' state hashes every tick, and a game resumed from a saved game records a replay that
 * starts from the saved shared state, without the local section, and plays back to the uninterrupted game's state hashes.
 */
final class ReplayPlayerTest {
    private static final int TICK_COUNT = 1500;
    private static final int LOCKSTEP_TICK_COUNT = 1200;
    private static final int PATROL_TICK = 40;
    private static final int MOVE_TICK = 600;
    /**
     * The tick of the forward seek: just after the person queued the scout's third order.
     */
    private static final int SEEK_TICK = 302;
    /**
     * The tick of the seek back, between two snapshots of the player.
     */
    private static final int SEEK_BACK_TICK = 155;
    /**
     * The ticks between two snapshots of the seeking player.
     */
    private static final int SNAPSHOT_INTERVAL = 100;
    /**
     * The snapshots whose bytes the thinned timeline keeps.
     */
    private static final int KEPT_SNAPSHOTS = 4;
    /**
     * The tick the resumed game was saved at, before the person's last order.
     */
    private static final int SAVE_TICK = 500;

    /**
     * Returns the recorded state hash of a tick: the hash after the tick before it ran.
     */
    private static long getRecordedHash(@NotNull List<@NotNull Long> tickHashes, int tick) {
        return tickHashes.get(tick - 1);
    }


    private final @NotNull ReplayGameScenario scenario;
    private final @NotNull EngineReplayFormat format;

    ReplayPlayerTest() throws IOException {
        this.scenario = new ReplayGameScenario();
        this.format   = this.scenario.createFormat(ReplayGameScenario.createIdentity("1.0.0", 1));
    }

    @Test
    void skirmish_replay_reaches_the_recorded_state_hash_every_tick() throws IOException {
        List<Long> live = new ArrayList<>();
        List<Long> played = new ArrayList<>();
        EngineReplay replay = this.format.read(this.format.write(this.scenario.record(this.format, TICK_COUNT, live)));
        ReplayInputs inputs = this.scenario.play(replay, this.scenario.createGame(replay.getSetup()), null, played);

        Assertions.assertEquals(TICK_COUNT, live.size());
        Assertions.assertEquals(live, played);
        Assertions.assertTrue(replay.getCheckpointCount() > 0);
        Assertions.assertEquals(0, inputs.getMismatchCount());
    }

    @Test
    void replay_seek_reaches_the_recorded_state_hash_of_its_tick_forward_back_and_at_the_end() throws IOException {
        List<Long> live = new ArrayList<>();
        EngineReplay replay = this.format.read(this.format.write(this.scenario.record(this.format, TICK_COUNT, live)));
        Game game = this.scenario.createGame(replay.getSetup());
        ReplayInputs inputs = replay.createInputs(null);
        ReplayPlayer player = new ReplayPlayer(game, inputs, replay.getEndTick(), SNAPSHOT_INTERVAL);

        player.seek(SEEK_TICK);

        Assertions.assertEquals(SEEK_TICK, player.getTick());
        Assertions.assertEquals(getRecordedHash(live, SEEK_TICK), game.computeStateHash());

        player.seek(SEEK_BACK_TICK);

        Assertions.assertEquals(SEEK_BACK_TICK, player.getTick());
        Assertions.assertEquals(getRecordedHash(live, SEEK_BACK_TICK), game.computeStateHash());

        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline, "the game can snapshot");
        Assertions.assertEquals(1, timeline.getRestoreCount(), "a seek back restores the snapshot before it");
        Assertions.assertTrue(player.runTick());
        Assertions.assertEquals(getRecordedHash(live, SEEK_BACK_TICK + 1), game.computeStateHash(), "the playback goes on after a seek back");

        player.seek(TICK_COUNT + 1);

        Assertions.assertTrue(player.isFinished());
        Assertions.assertEquals(TICK_COUNT, player.getTick(), "a seek stops at the end of the replay");
        Assertions.assertEquals(getRecordedHash(live, TICK_COUNT), game.computeStateHash());
        Assertions.assertFalse(player.runTick());

        player.seek(-1);

        Assertions.assertEquals(0, player.getTick(), "a seek stops at the start of the replay");
        Assertions.assertEquals(0, inputs.getMismatchCount());
    }

    @Test
    void a_seek_back_past_thinned_snapshots_restores_the_nearest_earlier_kept_one() throws IOException {
        List<Long> live = new ArrayList<>();
        EngineReplay replay = this.format.read(this.format.write(this.scenario.record(this.format, TICK_COUNT, live)));
        Game game = this.scenario.createGame(replay.getSetup());
        ReplayInputs inputs = replay.createInputs(null);
        ReplayPlayer player = new ReplayPlayer(game, inputs, replay.getEndTick(), SNAPSHOT_INTERVAL);
        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline, "the game can snapshot");
        Assertions.assertEquals(ReplayPlayer.DEFAULT_SNAPSHOT_BYTE_LIMIT, timeline.getSnapshotByteLimit());

        player.seek(1);
        timeline.setSnapshotByteLimit(timeline.getCosts().getSnapshotBytes() * KEPT_SNAPSHOTS);
        player.seek(TICK_COUNT);

        int restoredTick = timeline.findSnapshotTick(SEEK_BACK_TICK);

        Assertions.assertTrue(timeline.getCosts().getSnapshotBytes() <= timeline.getSnapshotByteLimit());
        Assertions.assertTrue(timeline.getSnapshotCount() < TICK_COUNT / SNAPSHOT_INTERVAL, "the timeline thinned its snapshots");
        Assertions.assertTrue(timeline.hasSnapshot(0), "the start snapshot stays");
        Assertions.assertTrue(restoredTick < SEEK_BACK_TICK - SNAPSHOT_INTERVAL, "the snapshots near the seek's target were thinned");

        player.seek(SEEK_BACK_TICK);

        Assertions.assertEquals(getRecordedHash(live, SEEK_BACK_TICK), game.computeStateHash());
        Assertions.assertEquals(SEEK_BACK_TICK - restoredTick, timeline.getResimulatedTicks(), "the seek runs on from the kept snapshot");
        Assertions.assertEquals(0, inputs.getMismatchCount());
    }

    @Test
    void paused_player_runs_no_tick_and_a_faster_one_runs_more() throws IOException {
        EngineReplay replay = this.scenario.record(this.format, TICK_COUNT, new ArrayList<>());
        Game game = this.scenario.createGame(replay.getSetup());
        ReplayPlayer player = new ReplayPlayer(game, replay.createInputs(null), replay.getEndTick());
        long tickMilliseconds = game.getDefinition().getTickRate().getMilliseconds();

        Assertions.assertEquals(1, player.update(tickMilliseconds));

        player.setPaused(true);

        Assertions.assertEquals(0, player.update(tickMilliseconds));

        player.setPaused(false);
        player.getPacer().setSpeed(4);

        Assertions.assertEquals(4, player.update(tickMilliseconds));
        Assertions.assertEquals(5, player.getTick());
    }

    @Test
    void replay_of_another_game_reports_a_mismatch_at_every_checkpoint() throws IOException {
        List<Integer> mismatchTicks = new ArrayList<>();
        EngineReplay replay = this.format.read(this.format.write(this.scenario.record(this.format, TICK_COUNT, new ArrayList<>())));
        Game otherGame = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED + 1));
        ReplayInputs inputs = this.scenario.play(replay, otherGame, (tick, recordedHash, localHash, mismatchCount) -> {
            Assertions.assertNotEquals(recordedHash, localHash);
            mismatchTicks.add(tick);
        }, new ArrayList<>());

        Assertions.assertEquals(replay.getCheckpointCount(), inputs.getMismatchCount());
        Assertions.assertEquals(replay.getCheckpointCount(), mismatchTicks.size());
        Assertions.assertEquals(ReplayGameScenario.CHECKPOINT_INTERVAL, mismatchTicks.getFirst());
    }

    @Test
    void replay_of_a_lockstep_game_reaches_every_peer_state_hash_every_tick() throws IOException {
        LockstepGameScenario lockstep = new LockstepGameScenario();
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        List<LockstepGameScenario.Machine> machines = List.of(
                lockstep.createMachine(first, network.getTransport(first), LockstepGameScenario.SEED, PATROL_TICK),
                lockstep.createMachine(second, network.getTransport(second), LockstepGameScenario.SEED, MOVE_TICK)
        );
        GameSetupCodec setupCodec = new GameSetupCodec(List.of(lockstep.getScenario().getWardens(), lockstep.getScenario().getRaiders()), List.of());
        EngineReplayFormat lockstepFormat = new EngineReplayFormat(ReplayGameScenario.createIdentity("1.0.0", 1), lockstep.getCommands(), setupCodec);
        ReplayRecorder recorder = lockstepFormat.createRecorder(machines.getFirst().getGame(), ReplayGameScenario.CHECKPOINT_INTERVAL);

        machines.getFirst().setRecorder(recorder);
        LockstepGameScenario.run(machines, LOCKSTEP_TICK_COUNT, () -> {
        });

        EngineReplay replay = lockstepFormat.read(lockstepFormat.write(recorder.createReplay()));
        ReplayInputs inputs = replay.createInputs(null);
        ReplayPlayer player = new ReplayPlayer(lockstep.createGame(replay.getSetup()), inputs, replay.getEndTick());
        Simulation simulation = player.getSimulation();
        List<Long> played = new ArrayList<>();

        while (player.runTick()) {
            played.add(simulation.computeTickHash());
        }

        Assertions.assertEquals(2, replay.getCommandCount());
        Assertions.assertEquals(machines.get(0).getTickHashes(), played);
        Assertions.assertEquals(machines.get(1).getTickHashes(), played);
        Assertions.assertEquals(0, inputs.getMismatchCount());
    }

    @Test
    void game_resumed_from_a_saved_game_records_a_replay_from_the_saved_state() throws IOException {
        List<Long> uninterrupted = new ArrayList<>();
        List<Long> beforeSave = new ArrayList<>();
        List<Long> resumed = new ArrayList<>();
        List<Long> played = new ArrayList<>();
        EngineSaveFormat saveFormat = new EngineSaveFormat(this.format.getIdentity(), this.scenario.getSetupCodec());
        Game saved = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));

        this.scenario.record(this.format, TICK_COUNT, uninterrupted);
        this.scenario.record(this.format, saved, SAVE_TICK, beforeSave);

        EngineSave save = saveFormat.read(saveFormat.write(saveFormat.createSave(saved)));
        Game loaded = this.scenario.createGame(save.getSetup());

        save.restore(loaded);

        EngineReplay replay = this.format.read(this.format.write(this.scenario.record(this.format, loaded, TICK_COUNT, resumed)));
        Game replayed = this.scenario.createGame(replay.getSetup());
        ReplayInputs inputs = this.scenario.play(replay, replayed, null, played);

        StateSnapshot start = replay.getStartSnapshot();

        Assertions.assertEquals(SAVE_TICK, replay.getStartTick());
        Assertions.assertNotNull(start);
        Assertions.assertEquals(0, start.getLocalSize(), "the start snapshot leaves the recording machine's local section out");
        Assertions.assertTrue(save.getSnapshot().getLocalSize() > 0, "a save keeps the local section");
        Assertions.assertEquals(TICK_COUNT, replay.getEndTick());
        Assertions.assertEquals(TICK_COUNT, this.format.readSummary(this.format.write(replay)).getTick());
        Assertions.assertEquals(uninterrupted.subList(SAVE_TICK, TICK_COUNT), resumed, "the resumed game plays on as the saved one would have");
        Assertions.assertEquals(resumed, played, "the replay of the resumed game reaches its state hashes");
        Assertions.assertTrue(replay.getCommandCount() > 0, "the replay holds the orders after the save");
        Assertions.assertEquals(0, inputs.getMismatchCount());
        Assertions.assertThrows(IllegalStateException.class, () -> replay.restoreStart(replayed), "a replay starts a game before its first tick");
    }
}

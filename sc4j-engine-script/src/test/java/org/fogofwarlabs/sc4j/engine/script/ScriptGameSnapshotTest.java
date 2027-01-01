package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests a script machine as a part of a game's state ({@link StateSnapshot}): a restore into another game, a rollback, and the refusal of the
 * state by a machine of the other QuickJS build.
 */
@RequiresWasmtime
final class ScriptGameSnapshotTest {
    private static final long SEED = 0x5C4A_2026_1206_00B8L;

    private static final int CAPTURE_STEP = 10;
    private static final int RUN_STEPS = 20;

    private static final int REPLACE_INTERVAL = 4;
    private static final int BEACON_COUNT = 3;

    private static final int POWER_FACTOR = 7;
    private static final int POWER_OFFSET = 3;

    private static final @NotNull SystemKey<BeaconScriptSystem> KEY = SystemKey.of("beacon-script", BeaconScriptSystem.class);

    private static final @NotNull String BEACON_SCRIPT = """
                                                         var beacons = [];
                                                         var history = [];
                                                         function addBeacon(handle) { beacons.push(handle); }
                                                         function replaceBeacon(oldHandle, newHandle) { beacons[beacons.indexOf(oldHandle)] = newHandle; }
                                                         function step(n) {
                                                             var sum = 0;
                                                             for (var i = 0; i < beacons.length; i++) sum += beaconPower(beacons[i]) * (n + i);
                                                             history.push({ n: n, sum: sum, noise: Math.random() });
                                                             return sum + history.length;
                                                         }
                                                         """;

    /**
     * Represents a host object of the beacon system.
     */
    private static final class Beacon {
        private final int id;
        private final int power;

        private Beacon(int id) {
            this.id    = id;
            this.power = id * POWER_FACTOR + POWER_OFFSET;
        }
    }

    /**
     * Runs the beacon script every step and keeps the beacons that the script names by handles; it writes its beacons, its total and the
     * machine into the game's state snapshot.
     */
    private static final class BeaconScriptSystem implements GameSystem, SnapshotContributor, StateHashContributor {
        private final @NotNull ScriptMachine machine;
        private final @NotNull ScriptHandles<Beacon> handles;
        private final @NotNull List<@NotNull Beacon> beacons;

        private int nextBeaconId;
        private long total;

        private BeaconScriptSystem(@NotNull ScriptMachine machine) {
            this.machine = machine;
            this.handles = machine.createHandles(new ScriptHandleCodec<>() {
                @Override
                public void writeObject(@NotNull StateSnapshotWriter writer, @NotNull Beacon object) {
                    writer.writeInt(object.id);
                }

                @Override
                public @NotNull Beacon readObject(@NotNull StateSnapshotReader reader) throws IOException {
                    return BeaconScriptSystem.this.requireBeacon(reader.readInt());
                }
            });
            this.beacons = new ArrayList<>();

            this.nextBeaconId = 0;
            this.total        = 0;

            try {
                machine.defineFunction("beaconPower", 1, call -> call.getObject(0, this.handles).power);
                machine.evaluate("beacons.js", BEACON_SCRIPT);

                for (int index = 0; index < BEACON_COUNT; index++) {
                    machine.call("addBeacon", this.handles.addObject(this.createBeacon()));
                }
            } catch (ScriptException exception) {
                throw Exceptions.newIllegalStateException(exception, "The beacon script cannot start");
            }
        }

        /**
         * @return the total of the step results
         */
        private long getTotal() {
            return this.total;
        }

        /**
         * @return the beacon objects in the order of the system
         */
        private @NotNull List<@NotNull Beacon> getBeacons() {
            return this.beacons;
        }


        /**
         * Resolves what this system uses from the game. Called once, after every system exists.
         *
         * @param game the game
         */
        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
        }

        /**
         * Runs one step: replaces the oldest beacon every few steps, then runs the script.
         *
         * @param step the step number
         * @throws ScriptException if the script fails
         */
        private void runStep(int step) throws ScriptException {
            if (step % REPLACE_INTERVAL == REPLACE_INTERVAL - 1) {
                Beacon oldest = this.beacons.removeFirst();
                int oldHandle = this.handles.findHandle(oldest);

                this.handles.removeObject(oldest);

                int newHandle = this.handles.addObject(this.createBeacon());

                this.machine.call("replaceBeacon", oldHandle, newHandle);
            }

            this.total += ((Number) this.machine.call("step", step)).longValue();
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.nextBeaconId);
            writer.writeLong(this.total);
            writer.writeInt(this.beacons.size());

            for (Beacon beacon : this.beacons) {
                writer.writeInt(beacon.id);
            }

            this.machine.writeSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.nextBeaconId = reader.readInt();
            this.total        = reader.readLong();

            int count = reader.readCount(Integer.BYTES);

            this.beacons.clear();

            for (int index = 0; index < count; index++) {
                this.beacons.add(new Beacon(reader.readInt()));
            }

            this.machine.readSnapshot(reader);
        }

        /**
         * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.nextBeaconId);
            hash.mixLong(this.total);
            hash.mix(this.beacons.size());

            for (Beacon beacon : this.beacons) {
                hash.mix(beacon.id);
            }

            this.machine.contributeStateHash(hash, scope);
        }

        private @NotNull Beacon createBeacon() {
            Beacon beacon = new Beacon(this.nextBeaconId++);

            this.beacons.add(beacon);

            return beacon;
        }

        private @NotNull Beacon requireBeacon(int id) throws IOException {
            for (Beacon beacon : this.beacons) {
                if (beacon.id == id) {
                    return beacon;
                }
            }

            throw Exceptions.newIOException("The state snapshot names the missing beacon {0}.", id);
        }
    }

    private static @NotNull Game createGame(@NotNull ScriptMachine machine) {
        GameDefinition definition = new GameDefinition.Builder().useSystem(KEY, context -> new BeaconScriptSystem(machine)).build();
        PlayerSlot player = new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null);
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).addPlayer(player).build();

        return Game.create(definition, setup);
    }

    private static @NotNull List<@NotNull Long> runSteps(@NotNull Game game, int firstStep, int lastStep) throws ScriptException {
        List<Long> stateHashes = new ArrayList<>();

        for (int step = firstStep; step <= lastStep; step++) {
            game.getSystem(KEY).runStep(step);

            stateHashes.add(game.computeStateHash());
        }

        return stateHashes;
    }


    @Test
    void game_snapshot_carries_the_script_into_another_game() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();
        ScriptMachineSettings settings = new ScriptMachineSettings.Builder(SEED).build();

        try (ScriptMachine firstMachine = runtime.createMachine(settings);
             ScriptMachine secondMachine = runtime.createMachine(settings)) {
            Game first = createGame(firstMachine);
            Game second = createGame(secondMachine);

            runSteps(first, 1, CAPTURE_STEP);

            StateSnapshot snapshot = StateSnapshot.capture(first);

            List<Long> firstHashes = runSteps(first, CAPTURE_STEP + 1, CAPTURE_STEP + RUN_STEPS);

            snapshot.restore(second);

            BeaconScriptSystem firstSystem = first.getSystem(KEY);
            BeaconScriptSystem secondSystem = second.getSystem(KEY);

            for (Beacon beacon : secondSystem.getBeacons()) {
                int handle = secondSystem.handles.findHandle(beacon);

                Assertions.assertNotEquals(ScriptHandles.NO_HANDLE, handle);
                Assertions.assertSame(beacon, secondSystem.handles.findObject(handle));
                Assertions.assertTrue(firstSystem.getBeacons().stream().noneMatch(other -> other == beacon));
            }

            Assertions.assertEquals(firstHashes, runSteps(second, CAPTURE_STEP + 1, CAPTURE_STEP + RUN_STEPS));
            Assertions.assertEquals(firstSystem.getTotal(), secondSystem.getTotal());
        }
    }

    @Test
    void game_snapshot_rolls_the_script_back() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        try (ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build())) {
            Game game = createGame(machine);

            runSteps(game, 1, CAPTURE_STEP);

            StateSnapshot snapshot = StateSnapshot.capture(game);

            List<Long> firstHashes = runSteps(game, CAPTURE_STEP + 1, CAPTURE_STEP + RUN_STEPS);
            long firstTotal = game.getSystem(KEY).getTotal();

            snapshot.restore(game);

            Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());
            Assertions.assertEquals(firstHashes, runSteps(game, CAPTURE_STEP + 1, CAPTURE_STEP + RUN_STEPS));
            Assertions.assertEquals(firstTotal, game.getSystem(KEY).getTotal());
        }
    }

    @Test
    void game_snapshot_of_the_release_build_is_refused_by_the_debug_build() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        try (ScriptMachine release = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
             ScriptMachine debuggable = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setDebuggable(true).build())) {
            Game first = createGame(release);
            Game second = createGame(debuggable);

            runSteps(first, 1, CAPTURE_STEP);

            StateSnapshot snapshot = StateSnapshot.capture(first);

            Assertions.assertThrows(IOException.class, () -> snapshot.restore(second));
        }
    }
}

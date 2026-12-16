package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Tests that {@link StandardComputerPlayerSystem} runs one controller per computer slot in slot order without submitting commands.
 */
final class StandardComputerPlayerSystemTest {
    private static final int OPCODE_LOG = 0;
    private static final int OPCODE_WAIT = 1;
    private static final int OPCODE_END = 2;

    /**
     * The first value a player's script logs is its player index times this.
     */
    private static final int VALUES_PER_PLAYER = 10;

    /**
     * The player index of the second computer slot of {@link #createSetup()}, whose controller holds machine state in a machine game.
     */
    private static final int MACHINE_PLAYER_INDEX = 3;
    /**
     * The player index that no slot has, for a machine game whose controllers all hold shared state only.
     */
    private static final int NO_MACHINE_PLAYER_INDEX = -1;

    /**
     * Runs the script of one computer player: waits, then the instructions up to the first that stops the script.
     */
    private static final class ScriptController implements ComputerController {
        private final @NotNull Player player;
        private final @NotNull List<@NotNull String> log;
        private final int @NotNull [] program;

        private int position;
        private int wait;

        private ScriptController(@NotNull Player player, @NotNull List<@NotNull String> log, int @NotNull [] program) {
            this.player  = player;
            this.log     = log;
            this.program = program;

            this.position = 0;
            this.wait     = 0;
        }

        @Override
        public @NotNull Player getPlayer() {
            return this.player;
        }

        @Override
        public void update(@NotNull Game game) {
            if (this.wait > 0) {
                this.wait--;

                return;
            }

            while (true) {
                if (!this.execute(game)) {
                    return;
                }
            }
        }

        /**
         * Runs the instruction at the script position.
         *
         * @param game the game
         * @return {@code true} if the script goes on with the next instruction, {@code false} otherwise
         */
        private boolean execute(@NotNull Game game) {
            return switch (this.readOperand()) {
                case OPCODE_LOG -> {
                    this.log.add("player " + this.player.getIndex() + " says " + this.readOperand() + " at tick " + game.getClock().getGameTime());

                    yield true;
                }
                case OPCODE_WAIT -> {
                    this.wait = this.readOperand();

                    yield false;
                }
                case OPCODE_END -> {
                    this.position--;

                    yield false;
                }
                default -> throw Exceptions.newIllegalStateException("Unknown opcode.");
            };
        }

        private int readOperand() {
            return this.program[this.position++];
        }
    }

    /**
     * Plays one player without decisions and writes nothing in the snapshot while its state has a snapshot form in the game.
     */
    private static final class SnapshotController implements ComputerController, SnapshotContributor {
        private final @NotNull Player player;

        private boolean snapshotForm;

        private SnapshotController(@NotNull Player player) {
            this.player = player;

            this.snapshotForm = true;
        }

        @Override
        public @NotNull Player getPlayer() {
            return this.player;
        }

        @Override
        public void update(@NotNull Game game) {
        }

        @Override
        public boolean canSnapshot() {
            return this.snapshotForm;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) {
        }
    }

    /**
     * Plays one player without decisions and hashes its one value, which it may hold as machine state.
     */
    private static final class MachineController implements ComputerController, StateHashContributor {
        private final @NotNull Player player;
        private final boolean machineState;

        private MachineController(@NotNull Player player, boolean machineState) {
            this.player       = player;
            this.machineState = machineState;
        }

        @Override
        public @NotNull Player getPlayer() {
            return this.player;
        }

        @Override
        public void update(@NotNull Game game) {
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.player.getIndex());
        }

        @Override
        public boolean hasMachineState() {
            return this.machineState;
        }
    }

    /**
     * Fails on every command the simulation runs: computer players submit none.
     */
    private static final class FailingRecorder implements TickRecorder {
        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            throw Exceptions.newIllegalStateException("A computer player submitted a command.");
        }
    }

    @Test
    void computer_players_run_their_scripts_in_slot_order_and_submit_no_commands() {
        List<String> log = new ArrayList<>();
        Game game = createGame(log, createSetup());
        Simulation simulation = new Simulation(game);
        ComputerPlayerSystem system = game.getSystem(ComputerPlayerSystem.KEY);

        simulation.setRecorder(new FailingRecorder());

        for (int tick = 0; tick < 3; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of("player 1 says 10 at tick 1", "player 3 says 30 at tick 1",
                                        "player 1 says 11 at tick 3", "player 3 says 31 at tick 3"), log);
        Assertions.assertSame(game.getSystem(ComputerPlayerSystem.KEY), system);
        Assertions.assertNull(system.getController(game.getPlayer(0)));
        Assertions.assertNull(system.getController(game.getPlayer(2)));

        ComputerController controller = system.getController(game.getPlayer(1));

        Assertions.assertNotNull(controller);
        Assertions.assertSame(game.getPlayer(1), controller.getPlayer());
        Assertions.assertEquals(2, ((StandardComputerPlayerSystem) system).getControllers().size());
    }

    @Test
    void attach_should_reject_a_controller_of_another_player() {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem((game, player) -> new ScriptController(
                        game.getPlayer(0), new ArrayList<>(), new int[0]
                )))
                .build();

        Assertions.assertThrows(IllegalStateException.class, () -> Game.create(definition, createSetup()));
    }

    @Test
    void can_snapshot_should_require_every_controller_to_write_its_state() {
        List<SnapshotController> controllers = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem((game, player) -> {
                    SnapshotController controller = new SnapshotController(player);

                    controllers.add(controller);

                    return controller;
                }))
                .build();
        Game game = Game.create(definition, createSetup());

        Assertions.assertEquals(2, controllers.size());
        Assertions.assertTrue(game.canSnapshot());

        controllers.get(1).snapshotForm = false;

        Assertions.assertFalse(game.canSnapshot());
    }

    @Test
    void has_machine_state_should_answer_for_the_controllers_the_attach_created() {
        Game shared = createMachineGame(NO_MACHINE_PLAYER_INDEX);
        Game machine = createMachineGame(MACHINE_PLAYER_INDEX);
        StandardComputerPlayerSystem sharedSystem = (StandardComputerPlayerSystem) shared.getSystem(ComputerPlayerSystem.KEY);
        StandardComputerPlayerSystem machineSystem = (StandardComputerPlayerSystem) machine.getSystem(ComputerPlayerSystem.KEY);

        Assertions.assertFalse(sharedSystem.hasMachineState());
        Assertions.assertFalse(shared.hasMachineState());
        Assertions.assertTrue(machineSystem.hasMachineState(), "one controller holds machine state");
        Assertions.assertTrue(machine.hasMachineState(), "the game asks the system after the attach created its controllers");
    }

    @Test
    void get_system_should_fail_without_a_registered_computer_player_system() {
        Game game = Game.create(new GameDefinition.Builder().build(), createSetup());

        Assertions.assertFalse(game.hasSystem(ComputerPlayerSystem.KEY));
        Assertions.assertThrows(IllegalStateException.class, () -> game.getSystem(ComputerPlayerSystem.KEY));
    }

    private static @NotNull Game createGame(@NotNull List<@NotNull String> log, @NotNull GameSetup setup) {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(ComputerPlayerSystem.KEY, created -> new StandardComputerPlayerSystem((game, player) -> {
                    int base = player.getIndex() * VALUES_PER_PLAYER;
                    int[] program = {OPCODE_LOG, base, OPCODE_WAIT, 1, OPCODE_LOG, base + 1, OPCODE_END};

                    return new ScriptController(player, log, program);
                }))
                .addTickPhase(ComputerPlayerSystem.KEY)
                .build();

        return Game.create(definition, setup);
    }

    /**
     * Creates a game whose controllers hash their state, the controller of one player index with machine state.
     */
    private static @NotNull Game createMachineGame(int machinePlayer) {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem(
                        (game, player) -> new MachineController(player, player.getIndex() == machinePlayer)
                ))
                .build();

        return Game.create(definition, createSetup());
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, null))
                                                                                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                                                                                .addPlayer(new PlayerSlot(3, ControllerKind.COMPUTER, 3, 3, null))
                                                                                .build();
    }
}

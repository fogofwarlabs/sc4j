package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * Tests that the {@link SessionFactory} builds a session of every kind around a game's own {@link SimulationDriver}, and local and network games
 * without local player.
 */
final class SessionFactoryTest {
    private static final int TICK_LIMIT = 3;

    /**
     * A game's own driver: runs ticks up to a limit of its own and keeps the compute lane it gets.
     */
    private static final class LimitedDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private @Nullable ComputeLane compute;

        private LimitedDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;

            this.compute = null;
        }

        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        @Override
        public void setCompute(@Nullable ComputeLane compute) {
            this.compute = compute;
        }

        @Override
        public boolean runTick() {
            if (this.simulation.getTick() >= TICK_LIMIT) {
                return false;
            }

            this.simulation.tick();

            return true;
        }
    }

    private static @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(new GameDefinition.Builder().build(), setup);
    }

    @Test
    void sessions_of_every_kind_run_the_game_through_its_own_driver() {
        Game game = createGame();
        LocalInputs local = new LocalInputs();
        LimitedDriver driver = new LimitedDriver(new Simulation(game, local));
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);
        Player player = game.getPlayer(0);
        WorkScope work = new DirectWorkService().getRoot();
        NetworkEvents events = new NetworkEvents();

        commands.freeze();

        GameSession localSession = SessionFactory.createLocal(work, driver, commands, player, local);
        GameSession replay = SessionFactory.createReplay(work, driver, commands);
        GameSession network = SessionFactory.createNetwork(work, driver, commands, player, local, null, events);

        Assertions.assertEquals(GameSession.Kind.LOCAL, localSession.getKind());
        Assertions.assertSame(local, localSession.findCommandSink());
        Assertions.assertSame(player, localSession.findLocalPlayer());
        Assertions.assertEquals(GameSession.Kind.REPLAY, replay.getKind());
        Assertions.assertNull(replay.findCommandSink());
        Assertions.assertEquals(GameSession.Kind.NETWORK, network.getKind());
        Assertions.assertNull(network.findNetworkStatus(), "the game's own network runs without a status");
        Assertions.assertSame(events, network.findNetworkEvents());
        Assertions.assertNull(localSession.findNetworkEvents());
        Assertions.assertNull(replay.findNetworkEvents());
        Assertions.assertSame(local, network.findCommandSink());
        Assertions.assertSame(driver.getSimulation(), replay.getSimulation());
        Assertions.assertSame(game, network.getGame());
        Assertions.assertSame(commands, localSession.getCommands());
        Assertions.assertSame(commands, replay.getCommands());
        Assertions.assertSame(commands, network.getCommands());

        while (replay.runTick()) {
            Assertions.assertSame(driver, replay.getDriver());
        }

        Assertions.assertEquals(TICK_LIMIT, game.getClock().getTick(), "the session runs as the driver says");
    }

    @Test
    void a_network_session_without_a_local_player_has_no_command_sink() {
        Game game = createGame();
        LocalInputs local = new LocalInputs();
        LimitedDriver driver = new LimitedDriver(new Simulation(game, local));
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);
        WorkScope work = new DirectWorkService().getRoot();
        NetworkEvents events = new NetworkEvents();
        LockstepPeer peer = new LockstepPeer(0);
        LockstepSession lockstep = new LockstepSession(createGame(), new InMemoryLockstepNetwork(List.of(peer)).getTransport(peer), commands,
                                                       SessionRoster.of(List.of(peer), Collections.singletonList(null), peer),
                                                       new TurnSchedule(1, 1), events);

        commands.freeze();

        Assertions.assertNull(SessionFactory.createNetwork(work, driver, commands, null, null, null, events).findCommandSink());

        GameSession network = SessionFactory.createNetwork(work, lockstep, commands, null);

        Assertions.assertNull(network.findCommandSink());
        Assertions.assertSame(events, network.findNetworkEvents());
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> SessionFactory.createNetwork(work, driver, commands, null, local, null, events));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> SessionFactory.createNetwork(work, driver, commands, game.getPlayer(0), null, null, events));
    }

    @Test
    void create_replay_should_find_the_player_of_the_replay_also_in_a_driver_of_the_game() throws IOException {
        ReplayStart.Factory starts = () -> new ReplayStart(new Simulation(createGame()), TickInputs.NONE, ReplayEnd.atTick(TICK_LIMIT));
        ReplayPlayer player = new ReplayPlayer(starts, ReplayPlayer.PauseMode.NO_TICKS, TICK_LIMIT);
        LimitedDriver driver = new LimitedDriver(player.getSimulation());
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);
        WorkScope work = new DirectWorkService().getRoot();

        commands.freeze();

        GameSession wrapped = SessionFactory.createReplay(work, driver, player, commands);

        Assertions.assertSame(driver, wrapped.getDriver());
        Assertions.assertSame(player, wrapped.findReplayPlayer());
        Assertions.assertSame(player, SessionFactory.createReplay(work, player, commands).findReplayPlayer());
        Assertions.assertNull(SessionFactory.createReplay(work, driver, commands).findReplayPlayer());
    }

    @Test
    void create_local_should_run_a_game_without_local_player_whenever_asked() {
        Game game = createGame();
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        GameSession session = SessionFactory.createLocal(new DirectWorkService().getRoot(), game, commands);

        Assertions.assertEquals(GameSession.Kind.LOCAL, session.getKind());
        Assertions.assertNull(session.findLocalPlayer());
        Assertions.assertNull(session.findCommandSink());
        Assertions.assertTrue(session.runTick());
        Assertions.assertTrue(session.runTick());
        Assertions.assertEquals(2, game.getClock().getTick());

        session.close();
    }

    @Test
    void close_should_close_the_work_scope_of_the_session_only() {
        Game game = createGame();
        LocalInputs local = new LocalInputs();
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);
        WorkScope work = new DirectWorkService().getRoot();

        commands.freeze();

        GameSession session = SessionFactory.createLocal(work, game, commands, game.getPlayer(0), local, local);

        session.close();

        Assertions.assertEquals("process/game", session.getWork().getName());
        Assertions.assertTrue(session.getWork().isClosed());
        Assertions.assertFalse(work.isClosed());
    }

    @Test
    void a_session_gives_its_driver_the_compute_lane_of_its_work_scope_while_open() {
        Game game = createGame();
        LocalInputs local = new LocalInputs();
        LimitedDriver driver = new LimitedDriver(new Simulation(game, local));
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        GameSession session = SessionFactory.createLocal(new DirectWorkService().getRoot(), driver, commands, game.getPlayer(0), local);

        Assertions.assertSame(session.getWork().getCompute(), driver.compute);

        session.close();

        Assertions.assertNull(driver.compute, "the closed session clears the lane");
    }
}

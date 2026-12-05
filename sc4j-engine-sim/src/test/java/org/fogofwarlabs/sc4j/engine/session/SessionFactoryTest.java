package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the {@link SessionFactory} builds a session of every kind around a game's own {@link SimulationDriver}, with the game's command
 * types.
 */
final class SessionFactoryTest {
    private static final int TICK_LIMIT = 3;

    /**
     * A game's own driver: runs ticks up to a limit of its own.
     */
    private static final class LimitedDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private LimitedDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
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
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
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
        CommandSink outgoing = local;

        commands.freeze();

        GameSession localSession = SessionFactory.createLocal(driver, commands, player, local);
        GameSession replay = SessionFactory.createReplay(driver, commands);
        GameSession network = SessionFactory.createNetwork(driver, commands, null, outgoing);

        Assertions.assertEquals(GameSession.Kind.LOCAL, localSession.getKind());
        Assertions.assertSame(local, localSession.getCommandSink());
        Assertions.assertSame(player, localSession.getLocalPlayer());
        Assertions.assertEquals(GameSession.Kind.REPLAY, replay.getKind());
        Assertions.assertNull(replay.getCommandSink());
        Assertions.assertEquals(GameSession.Kind.NETWORK, network.getKind());
        Assertions.assertNull(network.getNetworkSession(), "the game's own network runs without an engine network session");
        Assertions.assertSame(outgoing, network.getCommandSink());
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
}

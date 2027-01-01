package org.fogofwarlabs.sc4j.example.rules;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.example.game.ExampleGameScenario;
import org.fogofwarlabs.sc4j.example.order.PauseProductionCommand;
import org.fogofwarlabs.sc4j.example.order.PauseProductionCommandType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the example's production pause: its command reads back what it wrote, a paused hall trains no worker until it is resumed, only the
 * owner pauses it, and a hall that changes its owner is resumed.
 */
final class ProductionPauseTest {
    private static final long SEED = 7L;
    private static final int WORKER_TIME = 60;

    @Test
    void a_paused_hall_trains_no_worker_until_its_owner_resumes_it() throws IOException {
        try (ExampleGameScenario scenario = new ExampleGameScenario()) {
            Game game = scenario.getGames().createGame(scenario.createSetup(SEED));
            Player owner = game.getPlayers().getFirst();
            Player other = game.getPlayers().get(1);
            Unit hall = ExampleGameScenario.findUnit(game, owner, "north-hall");
            Unit worker = ExampleGameScenario.findUnit(game, owner, "north-worker");
            PauseProductionCommandType command = scenario.getContent().getOrders().getPauseCommand();
            ProductionPause pause = game.getSystem(ProductionPause.KEY);

            Assertions.assertNotNull(hall);
            Assertions.assertNotNull(worker);

            UnitType workerType = worker.findType();

            Assertions.assertNotNull(workerType);

            command.execute(game, other, command.create(game, hall, true));

            Assertions.assertFalse(pause.isPaused(hall), "another player's command changes nothing");

            command.execute(game, owner, command.create(game, hall, true));

            Assertions.assertTrue(pause.isPaused(hall));

            int workers = this.countWorkers(game, owner, workerType);
            Simulation simulation = new Simulation(game);

            for (int tick = 0; tick < 4 * WORKER_TIME; tick++) {
                simulation.tick();
            }

            Assertions.assertEquals(workers, this.countWorkers(game, owner, workerType), "the paused hall trains no worker");

            command.execute(game, owner, command.create(game, hall, false));

            for (int tick = 0; tick < 4 * WORKER_TIME; tick++) {
                simulation.tick();
            }

            Assertions.assertTrue(this.countWorkers(game, owner, workerType) > workers, "the resumed hall trains workers");
        }
    }

    @Test
    void a_paused_hall_is_resumed_when_its_owner_changes() throws IOException {
        try (ExampleGameScenario scenario = new ExampleGameScenario()) {
            Game game = scenario.getGames().createGame(scenario.createSetup(SEED));
            Unit hall = ExampleGameScenario.findUnit(game, game.getPlayers().getFirst(), "north-hall");
            ProductionPause pause = game.getSystem(ProductionPause.KEY);

            Assertions.assertNotNull(hall);

            pause.setPaused(hall, true);
            game.getUnitLifecycle().transfer(hall, game.getPlayers().get(1));

            Assertions.assertFalse(pause.isPaused(hall));
        }
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        try (ExampleGameScenario scenario = new ExampleGameScenario()) {
            Game game = scenario.getGames().createGame(scenario.createSetup(SEED));
            Unit hall = ExampleGameScenario.findUnit(game, game.getPlayers().getFirst(), "north-hall");
            PauseProductionCommandType command = scenario.getContent().getOrders().getPauseCommand();
            CommandOutput output = new CommandOutput();

            Assertions.assertNotNull(hall);

            command.write(command.create(game, hall, true), output);

            PauseProductionCommand read = command.read(new CommandInput(output.toByteArray()));

            Assertions.assertEquals(PauseProductionCommandType.PAYLOAD_LENGTH, output.getLength());
            Assertions.assertSame(hall, game.getPool(Unit.KIND).resolve(read.getProducer()));
            Assertions.assertTrue(read.isPaused());
        }
    }

    private int countWorkers(@NotNull Game game, @NotNull Player owner, @NotNull UnitType workerType) {
        return game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, owner, workerType);
    }
}

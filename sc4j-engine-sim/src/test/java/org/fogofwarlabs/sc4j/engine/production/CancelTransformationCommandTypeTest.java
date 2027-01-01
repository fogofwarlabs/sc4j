package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine transformation cancel command: its payload round trip and the cancel of the issuing player's units only.
 */
final class CancelTransformationCommandTypeTest {
    private static final int CANCEL_ID = 10;
    private static final int FULL_REFUND_PERCENT = 100;
    private static final int ORE = 500;
    private static final int POSITION = 200;

    private final @NotNull TransformationScenario scenario;

    private final @NotNull CancelTransformationCommandType cancel;

    CancelTransformationCommandTypeTest() {
        this.scenario = new TransformationScenario();

        this.cancel = new CancelTransformationCommandType(CANCEL_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Unit tank = this.scenario.createUnit(game, game.getPlayer(0), this.scenario.getTank(), POSITION, POSITION);
        CancelTransformationCommand command = this.cancel.create(game, tank);
        CommandOutput output = new CommandOutput();

        this.cancel.write(command, output);

        CancelTransformationCommand read = this.cancel.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(CancelTransformationCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(CANCEL_ID, this.cancel.getId());
        Assertions.assertEquals(command.getUnit(), read.getUnit());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new CancelTransformationCommandType(-1));
    }

    @Test
    void execute_should_cancel_only_the_transformation_of_the_issuing_players_unit() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Unit tank = this.scenario.createUnit(game, game.getPlayer(0), this.scenario.getTank(), POSITION, POSITION);

        economy.setAmount(game.getPlayer(0), this.scenario.getOre(), ORE);
        transformations.startTransformation(tank, this.scenario.getBunker());

        this.cancel.execute(game, game.getPlayer(1), this.cancel.create(game, tank));

        Assertions.assertTrue(transformations.isTransforming(tank));

        this.cancel.execute(game, game.getPlayer(0), this.cancel.create(game, tank));

        Assertions.assertFalse(transformations.isTransforming(tank));
        Assertions.assertSame(this.scenario.getTank(), tank.findType());
        Assertions.assertEquals(ORE, economy.getAmount(game.getPlayer(0), this.scenario.getOre()));
    }
}

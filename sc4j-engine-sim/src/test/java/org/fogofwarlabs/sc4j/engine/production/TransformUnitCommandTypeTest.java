package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine transformation command: its payload round trip and the transformation of the issuing player's units only.
 */
final class TransformUnitCommandTypeTest {
    private static final int TRANSFORM_ID = 9;
    private static final int FULL_REFUND_PERCENT = 100;
    private static final int ORE = 500;
    private static final int POSITION = 200;
    private static final int MISSING_TYPE_INDEX = 99;

    private final @NotNull TransformationScenario scenario;

    private final @NotNull TransformUnitCommandType transform;

    TransformUnitCommandTypeTest() {
        this.scenario = new TransformationScenario();

        this.transform = new TransformUnitCommandType(TRANSFORM_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Unit tank = this.scenario.createUnit(game, game.getPlayer(0), this.scenario.getTank(), POSITION, POSITION);
        TransformUnitCommand command = this.transform.create(game, tank, this.scenario.getSiegeTank());
        CommandOutput output = new CommandOutput();

        this.transform.write(command, output);

        TransformUnitCommand read = this.transform.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(TransformUnitCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(TRANSFORM_ID, this.transform.getId());
        Assertions.assertEquals(command.getUnit(), read.getUnit());
        Assertions.assertEquals(game.getContent().getTable(UnitType.KIND).indexOf(this.scenario.getSiegeTank()), read.getUnitTypeIndex());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new TransformUnitCommandType(-1));
    }

    @Test
    void execute_should_transform_only_units_of_the_issuing_player() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, game.getPlayer(0), this.scenario.getTank(), POSITION, POSITION);

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.scenario.getOre(), ORE);

        this.transform.execute(game, game.getPlayer(1), this.transform.create(game, tank, this.scenario.getSiegeTank()));
        this.transform.execute(game, game.getPlayer(0), new TransformUnitCommand(game.getPool(Unit.KIND).createRef(tank), MISSING_TYPE_INDEX));

        Assertions.assertFalse(transformations.isTransforming(tank));

        this.transform.execute(game, game.getPlayer(0), this.transform.create(game, tank, this.scenario.getSiegeTank()));

        Assertions.assertTrue(transformations.isTransforming(tank));
    }
}

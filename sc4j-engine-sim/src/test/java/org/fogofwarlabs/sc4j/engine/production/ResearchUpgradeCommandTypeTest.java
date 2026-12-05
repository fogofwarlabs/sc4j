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
 * Tests the engine upgrade command: its payload reads back into an equal command, and it starts the next upgrade level at the issuing player's
 * producer only and ignores an unknown upgrade.
 */
final class ResearchUpgradeCommandTypeTest {
    private static final int UPGRADE_ID = 7;

    private final @NotNull ResearchScenario scenario;

    private final @NotNull ResearchUpgradeCommandType upgrade;

    ResearchUpgradeCommandTypeTest() {
        this.scenario = new ResearchScenario();

        this.upgrade = new ResearchUpgradeCommandType(UPGRADE_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.scenario.createGame(0);
        Unit producer = this.scenario.createAcademy(game, game.getPlayer(0));
        ResearchUpgradeCommand command = this.upgrade.create(game, producer, this.scenario.getPlating());
        CommandOutput output = new CommandOutput();

        this.upgrade.write(command, output);

        ResearchUpgradeCommand read = this.upgrade.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(ResearchUpgradeCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(UPGRADE_ID, this.upgrade.getId());
        Assertions.assertEquals(command.getProducer(), read.getProducer());
        Assertions.assertEquals(command.getUpgradeIndex(), read.getUpgradeIndex());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ResearchUpgradeCommandType(-1));
    }

    @Test
    void execute_should_upgrade_only_at_producers_of_the_issuing_player() {
        Game game = this.scenario.createGame(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, game.getPlayer(0));

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.scenario.getOre(), ResearchScenario.UPGRADE_BASE_COST);

        this.upgrade.execute(game, game.getPlayer(1), this.upgrade.create(game, producer, this.scenario.getPlating()));

        Assertions.assertFalse(research.isResearching(producer));

        this.upgrade.execute(game, game.getPlayer(0), new ResearchUpgradeCommand(game.getPool(Unit.KIND).createRef(producer), 99));

        Assertions.assertFalse(research.isResearching(producer));

        this.upgrade.execute(game, game.getPlayer(0), this.upgrade.create(game, producer, this.scenario.getPlating()));

        Assertions.assertSame(this.scenario.getPlating(), research.getResearchedUpgrade(producer));
    }
}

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
 * Tests the engine research cancel command: its payload reads back into an equal command, and it cancels the research of the issuing player's
 * producer only, refunding the research system's share.
 */
final class CancelResearchCommandTypeTest {
    private static final int CANCEL_ID = 8;
    private static final int FULL_REFUND_PERCENT = 100;

    private final @NotNull ResearchScenario scenario;

    private final @NotNull CancelResearchCommandType cancel;

    CancelResearchCommandTypeTest() {
        this.scenario = new ResearchScenario();

        this.cancel = new CancelResearchCommandType(CANCEL_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Unit producer = this.scenario.createAcademy(game, game.getPlayer(0));
        CancelResearchCommand command = this.cancel.create(game, producer);
        CommandOutput output = new CommandOutput();

        this.cancel.write(command, output);

        CancelResearchCommand read = this.cancel.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(CancelResearchCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(CANCEL_ID, this.cancel.getId());
        Assertions.assertEquals(command.getProducer(), read.getProducer());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new CancelResearchCommandType(-1));
    }

    @Test
    void execute_should_cancel_only_the_research_of_the_issuing_players_producer() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Unit producer = this.scenario.createAcademy(game, game.getPlayer(0));

        economy.setAmount(game.getPlayer(0), this.scenario.getOre(), ResearchScenario.TECH_COST);
        research.startResearch(producer, this.scenario.getShieldWall());

        this.cancel.execute(game, game.getPlayer(1), this.cancel.create(game, producer));

        Assertions.assertTrue(research.isResearching(producer));

        this.cancel.execute(game, game.getPlayer(0), this.cancel.create(game, producer));

        Assertions.assertFalse(research.isResearching(producer));
        Assertions.assertEquals(ResearchScenario.TECH_COST, economy.getAmount(game.getPlayer(0), this.scenario.getOre()));
    }
}

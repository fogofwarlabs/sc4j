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
 * Tests the engine research command: its payload reads back into an equal command, and it starts the research at the issuing player's producer
 * only and ignores an unknown tech.
 */
final class ResearchTechCommandTypeTest {
    private static final int RESEARCH_ID = 6;

    private final @NotNull ResearchScenario scenario;

    private final @NotNull ResearchTechCommandType research;

    ResearchTechCommandTypeTest() {
        this.scenario = new ResearchScenario();

        this.research = new ResearchTechCommandType(RESEARCH_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.scenario.createGame(0);
        Unit producer = this.scenario.createAcademy(game, game.getPlayer(0));
        ResearchTechCommand command = this.research.create(game, producer, this.scenario.getShieldWall());
        CommandOutput output = new CommandOutput();

        this.research.write(command, output);

        ResearchTechCommand read = this.research.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(ResearchTechCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(RESEARCH_ID, this.research.getId());
        Assertions.assertEquals(command.getProducer(), read.getProducer());
        Assertions.assertEquals(command.getTechIndex(), read.getTechIndex());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ResearchTechCommandType(-1));
    }

    @Test
    void execute_should_research_only_at_producers_of_the_issuing_player() {
        Game game = this.scenario.createGame(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, game.getPlayer(0));

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.scenario.getOre(), ResearchScenario.TECH_COST);

        this.research.execute(game, game.getPlayer(1), this.research.create(game, producer, this.scenario.getShieldWall()));

        Assertions.assertFalse(research.isResearching(producer));

        this.research.execute(game, game.getPlayer(0), new ResearchTechCommand(game.getPool(Unit.KIND).createRef(producer), 99));

        Assertions.assertFalse(research.isResearching(producer));

        this.research.execute(game, game.getPlayer(0), this.research.create(game, producer, this.scenario.getShieldWall()));

        Assertions.assertSame(this.scenario.getShieldWall(), research.getResearchedTech(producer));
    }
}

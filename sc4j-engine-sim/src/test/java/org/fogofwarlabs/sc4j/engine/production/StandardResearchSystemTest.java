package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine default research system: research and upgrade levels finish after their time and cost, one research runs at a time per
 * producer and a player researches a tech or an upgrade at one producer at a time, a researched tech is refused by the action's own condition, an
 * upgrade keeps the time, refund and level it started at, a finished upgrade neither lowers the level nor exceeds the maximum, an upgrade written
 * to the columns researches the next level, a cancelled research refunds the share of its cost, and a producer that leaves the game loses its
 * research.
 */
final class StandardResearchSystemTest {
    private static final int FULL_REFUND_PERCENT = 100;
    private static final int HALF_REFUND_PERCENT = 50;
    private static final int PERCENT = 100;

    private final @NotNull ResearchScenario scenario;

    StandardResearchSystemTest() {
        this.scenario = new ResearchScenario();
    }

    @Test
    void research_and_upgrades_finish_after_their_time() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);
        TechType tech = this.scenario.getShieldWall();
        UpgradeType upgrade = this.scenario.getPlating();

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(),
                                                    ResearchScenario.TECH_COST + ResearchScenario.UPGRADE_BASE_COST +
                                                    ResearchScenario.UPGRADE_BASE_COST + ResearchScenario.UPGRADE_COST_FACTOR);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, tech));
        Assertions.assertSame(ActionVerdict.BUSY, research.startUpgrade(producer, upgrade));
        Assertions.assertTrue(research.isResearching(producer));
        Assertions.assertSame(tech, research.getResearchedTech(producer));
        Assertions.assertEquals(ResearchScenario.TECH_TIME, research.getResearchTotalTime(producer));

        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertTrue(game.getContent().getPlayerTable(TechType.KIND).get(PlayerProperties.TECH_RESEARCHED, player, tech));
        Assertions.assertSame(StandardRequirementResult.ALREADY_RESEARCHED, research.startResearch(producer, tech).getRequirement());
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));
        Assertions.assertSame(upgrade, research.getResearchedUpgrade(producer));

        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()));

        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME + ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(2, game.getContent().getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertFalse(research.isResearching(producer));
        Assertions.assertEquals(0, research.getResearchTotalTime(producer));
    }

    @Test
    void a_player_researches_a_tech_at_one_producer_at_a_time() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);
        Unit otherProducer = this.scenario.createAcademy(game, player);
        TechType tech = this.scenario.getShieldWall();

        economy.setAmount(player, this.scenario.getOre(), ResearchScenario.TECH_COST + ResearchScenario.TECH_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, tech));
        Assertions.assertSame(ActionVerdict.BUSY, research.startResearch(otherProducer, tech));
        Assertions.assertEquals(ResearchScenario.TECH_COST, economy.getAmount(player, this.scenario.getOre()), "the refused research spends nothing");
        Assertions.assertTrue(research.cancelResearch(producer));
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(otherProducer, tech));
    }

    @Test
    void a_player_researches_an_upgrade_at_one_producer_at_a_time() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        Player opponent = game.getPlayer(1);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);
        Unit otherProducer = this.scenario.createAcademy(game, player);
        Unit opponentProducer = this.scenario.createAcademy(game, opponent);
        UpgradeType upgrade = this.scenario.getPlating();

        economy.setAmount(player, this.scenario.getOre(),
                          ResearchScenario.UPGRADE_BASE_COST + ResearchScenario.UPGRADE_BASE_COST + ResearchScenario.UPGRADE_COST_FACTOR);
        economy.setAmount(opponent, this.scenario.getOre(), ResearchScenario.UPGRADE_BASE_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));
        Assertions.assertSame(ActionVerdict.BUSY, research.startUpgrade(otherProducer, upgrade));
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(opponentProducer, upgrade));

        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(otherProducer, upgrade));
    }

    @Test
    void an_upgrade_keeps_the_time_refund_and_level_it_started_at() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        PlayerTable<UpgradeType> levels = game.getContent().getPlayerTable(UpgradeType.KIND);
        Unit producer = this.scenario.createAcademy(game, player);
        UpgradeType upgrade = this.scenario.getPlating();
        int secondLevelCost = ResearchScenario.UPGRADE_BASE_COST + ResearchScenario.UPGRADE_COST_FACTOR;
        int secondLevelTime = ResearchScenario.UPGRADE_TIME + ResearchScenario.UPGRADE_TIME;

        levels.set(PlayerProperties.UPGRADE_LEVEL, player, upgrade, 1);
        economy.setAmount(player, this.scenario.getOre(), secondLevelCost);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));

        levels.set(PlayerProperties.UPGRADE_LEVEL, player, upgrade, 0);

        Assertions.assertEquals(secondLevelTime, research.getResearchTotalTime(producer));
        Assertions.assertTrue(research.cancelResearch(producer));
        Assertions.assertEquals(secondLevelCost, economy.getAmount(player, this.scenario.getOre()), "the refund of the second level");

        levels.set(PlayerProperties.UPGRADE_LEVEL, player, upgrade, 1);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));

        levels.set(PlayerProperties.UPGRADE_LEVEL, player, upgrade, 0);
        this.scenario.runTicks(game, secondLevelTime);

        Assertions.assertEquals(2, levels.get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
    }

    @Test
    void a_finished_upgrade_neither_lowers_the_level_nor_exceeds_the_maximum() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        PlayerTable<UpgradeType> levels = game.getContent().getPlayerTable(UpgradeType.KIND);
        Unit producer = this.scenario.createAcademy(game, player);
        UpgradeType upgrade = this.scenario.getPlating();

        economy.setAmount(player, this.scenario.getOre(), ResearchScenario.UPGRADE_BASE_COST + ResearchScenario.UPGRADE_BASE_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));

        levels.set(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, player, upgrade, 0);
        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(0, levels.get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertFalse(research.isResearching(producer));

        levels.set(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, player, upgrade, ResearchScenario.UPGRADE_LEVELS);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));

        levels.set(PlayerProperties.UPGRADE_LEVEL, player, upgrade, 2);
        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(2, levels.get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertFalse(research.isResearching(producer));
    }

    @Test
    void an_upgrade_written_to_the_columns_researches_the_next_level() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        PlayerTable<UpgradeType> levels = game.getContent().getPlayerTable(UpgradeType.KIND);
        Unit producer = this.scenario.createAcademy(game, player);
        UpgradeType upgrade = this.scenario.getPlating();
        int upgradeIndex = game.getContent().getDefinition().getTypes(UpgradeType.KIND).indexOf(upgrade);

        levels.set(PlayerProperties.UPGRADE_LEVEL, player, upgrade, 1);
        units.getColumn(StandardResearchSystem.RESEARCH_UPGRADE).set(producer.getIndex(), upgradeIndex + 1);
        units.getColumn(StandardResearchSystem.RESEARCH_REMAINING_TIME).set(producer.getIndex(), ResearchScenario.UPGRADE_TIME);

        Assertions.assertSame(upgrade, research.getResearchedUpgrade(producer));
        Assertions.assertEquals(ResearchScenario.UPGRADE_TIME + ResearchScenario.UPGRADE_TIME, research.getResearchTotalTime(producer));

        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(2, levels.get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertFalse(research.isResearching(producer));
    }

    @Test
    void a_cancelled_research_refunds_the_share_of_its_cost() {
        Game game = this.scenario.createGame(HALF_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ResearchScenario.TECH_COST);

        Assertions.assertFalse(research.cancelResearch(producer));
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, this.scenario.getShieldWall()));

        this.scenario.runTicks(game, 1);

        Assertions.assertTrue(research.cancelResearch(producer));
        Assertions.assertFalse(research.isResearching(producer));
        Assertions.assertEquals(ResearchScenario.TECH_COST * HALF_REFUND_PERCENT / PERCENT,
                                game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()));

        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertFalse(game.getContent().getPlayerTable(TechType.KIND)
                                   .get(PlayerProperties.TECH_RESEARCHED, player, this.scenario.getShieldWall()));
    }

    @Test
    void a_producer_without_ore_or_leaving_the_game_researches_nothing() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);

        Assertions.assertSame(this.scenario.getOre(), research.checkResearch(producer, this.scenario.getShieldWall()).getResourceKind());

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ResearchScenario.TECH_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, this.scenario.getShieldWall()));

        game.getUnitLifecycle().remove(producer, RemovalCause.DEATH);
        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertFalse(game.getContent().getPlayerTable(TechType.KIND)
                                   .get(PlayerProperties.TECH_RESEARCHED, player, this.scenario.getShieldWall()));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()), "the spent cost is lost");
    }
}

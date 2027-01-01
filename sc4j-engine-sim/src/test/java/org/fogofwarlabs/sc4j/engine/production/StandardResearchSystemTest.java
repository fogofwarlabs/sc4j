package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tests the engine default research system: research and upgrade timing, costs and levels, one research per producer and per player, cancel
 * refunds and producers that leave the game.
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
        Assertions.assertSame(tech, research.findResearchedTech(producer));
        Assertions.assertEquals(ResearchScenario.TECH_TIME, research.getResearchTotalTime(producer));

        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertTrue(game.getContent().getPlayerTable(TechType.KIND).get(PlayerProperties.TECH_RESEARCHED, player, tech));
        Assertions.assertSame(StandardRequirementResult.ALREADY_RESEARCHED, research.startResearch(producer, tech).findRequirement());
        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));
        Assertions.assertSame(upgrade, research.findResearchedUpgrade(producer));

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
    void the_research_events_and_the_remaining_time_set_the_progress_and_tell_the_new_level() {
        List<String> completions = new ArrayList<>();
        AtomicBoolean holding = new AtomicBoolean(true);
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT, (context, events) -> {
            events.addListener(ResearchAdvancingEvent.TYPE, event -> event.setCancelled(holding.get()));
            events.addListener(ResearchCompletedEvent.TYPE, event -> completions.add(event.getResearch().getId().getName() + " " + event.getLevel()));
        });
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        PlayerTable<UpgradeType> levels = game.getContent().getPlayerTable(UpgradeType.KIND);
        Unit producer = this.scenario.createAcademy(game, player);
        UpgradeType upgrade = this.scenario.getPlating();

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ResearchScenario.UPGRADE_BASE_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, upgrade));

        this.scenario.runTicks(game, ResearchScenario.UPGRADE_TIME);

        Assertions.assertEquals(ResearchScenario.UPGRADE_TIME, research.getResearchRemainingTime(producer), "a held research keeps its time");

        holding.set(false);
        research.setResearchRemainingTime(producer, 1);

        Assertions.assertThrows(IllegalArgumentException.class, () -> research.setResearchRemainingTime(producer, -1));

        this.scenario.runTicks(game, 1);

        Assertions.assertFalse(research.isResearching(producer));
        Assertions.assertEquals(1, levels.get(PlayerProperties.UPGRADE_LEVEL, player, upgrade));
        Assertions.assertEquals(List.of(upgrade.getId().getName() + " 1"), completions);
    }

    @Test
    void a_producer_off_the_map_holds_its_research() {
        Game game = this.scenario.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        ResearchSystem research = game.getSystem(ResearchSystem.KEY);
        Unit producer = this.scenario.createAcademy(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ResearchScenario.UPGRADE_BASE_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startUpgrade(producer, this.scenario.getPlating()));

        game.getUnitLifecycle().enterContainer(producer, null);
        this.scenario.runTicks(game, 2 * ResearchScenario.UPGRADE_TIME);

        Assertions.assertTrue(research.isResearching(producer));
        Assertions.assertEquals(ResearchScenario.UPGRADE_TIME, research.getResearchRemainingTime(producer));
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

        Assertions.assertSame(this.scenario.getOre(), research.checkResearch(producer, this.scenario.getShieldWall()).findResourceKind());

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ResearchScenario.TECH_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, research.startResearch(producer, this.scenario.getShieldWall()));

        game.getUnitLifecycle().remove(producer, RemovalCause.DEATH);
        this.scenario.runTicks(game, ResearchScenario.TECH_TIME);

        Assertions.assertFalse(game.getContent().getPlayerTable(TechType.KIND)
                                   .get(PlayerProperties.TECH_RESEARCHED, player, this.scenario.getShieldWall()));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()), "the spent cost is lost");
    }
}

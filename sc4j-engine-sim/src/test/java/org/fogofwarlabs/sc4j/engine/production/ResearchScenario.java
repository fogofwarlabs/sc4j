package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCurve;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/**
 * Creates the games of the research tests: two players with academies, a tech and an upgrade paid in ore, and the engine default research
 * system.
 */
final class ResearchScenario {
    /**
     * The ore a tech costs.
     */
    static final int TECH_COST = 100;
    /**
     * The ticks a tech takes.
     */
    static final int TECH_TIME = 20;

    /**
     * The ore the first upgrade level costs.
     */
    static final int UPGRADE_BASE_COST = 10;
    /**
     * The ore each further upgrade level costs more.
     */
    static final int UPGRADE_COST_FACTOR = 10;
    /**
     * The ticks the first upgrade level takes, and each further level more.
     */
    static final int UPGRADE_TIME = 5;
    /**
     * The number of upgrade levels.
     */
    static final int UPGRADE_LEVELS = 3;

    private static final int UNIT_LIMIT = 4;

    private final @NotNull ResourceKind ore;
    private final @NotNull UnitType academy;

    private final @NotNull TechType shieldWall;
    private final @NotNull UpgradeType plating;

    /**
     * Creates a {@link ResearchScenario} instance.
     */
    ResearchScenario() {
        this.ore     = new ResourceKind(ContentId.of("test", "ore"));
        this.academy = new UnitType(ContentId.of("test", "academy"));

        this.shieldWall = new TechType(ContentId.of("test", "shield-wall"));
        this.plating    = new UpgradeType(ContentId.of("test", "plating"));
    }

    /**
     * @return the resource kind of the costs
     */
    @NotNull ResourceKind getOre() {
        return this.ore;
    }

    /**
     * @return the tech
     */
    @NotNull TechType getShieldWall() {
        return this.shieldWall;
    }

    /**
     * @return the upgrade
     */
    @NotNull UpgradeType getPlating() {
        return this.plating;
    }

    /**
     * Creates a game of two players whose tech and upgrade are available, with the research system of a refund share.
     *
     * @param refundPercent the share of its cost a cancelled research refunds
     * @return the created game
     */
    @NotNull Game createGame(int refundPercent) {
        return this.createGame(refundPercent, (context, events) -> {
        });
    }

    /**
     * Creates a game of two players whose tech and upgrade are available, with the research system of a refund share and listeners of the test.
     *
     * @param refundPercent the share of its cost a cancelled research refunds
     * @param listeners     the listeners of the test
     * @return the created game
     */
    @NotNull Game createGame(int refundPercent, @NotNull EventListenerFactory listeners) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(ResearchSystem.KEY, context -> new StandardResearchSystem(refundPercent))
                .addEventListeners(listeners)
                .addTickPhase(ResearchSystem.KEY);

        builder.getContent().register(this.ore);
        builder.getContent().register(this.academy,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 100)
                                                                                 .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                 .build());
        builder.getContent().register(this.shieldWall,
                                      new TypeDefinition.Builder<>(TechType.KIND).set(TechProperties.COST, ResourceCost.of(this.ore, TECH_COST))
                                                                                 .set(TechProperties.RESEARCH_TIME, TECH_TIME)
                                                                                 .build());
        builder.getContent().register(this.plating, new TypeDefinition.Builder<>(UpgradeType.KIND)
                .set(UpgradeProperties.COST, new LevelCost.Builder().set(this.ore, LevelCurve.linear(UPGRADE_BASE_COST, UPGRADE_COST_FACTOR)).build())
                .set(UpgradeProperties.TIME, LevelCurve.linear(UPGRADE_TIME, UPGRADE_TIME))
                .set(UpgradeProperties.MAXIMUM_LEVEL, UPGRADE_LEVELS)
                .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();
        Game game = Game.create(builder.build(), setup);

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player player = game.getPlayer(index);

            game.getContent().getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_AVAILABLE, player, this.shieldWall, true);
            game.getContent().getPlayerTable(UpgradeType.KIND).set(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, player, this.plating, UPGRADE_LEVELS);
        }

        return game;
    }

    /**
     * Spawns a completed academy of a player.
     *
     * @param game   the game
     * @param player the player
     * @return the academy
     */
    @NotNull Unit createAcademy(@NotNull Game game, @NotNull Player player) {
        Unit academyUnit = SkirmishScenario.spawnUnit(game, player, this.academy, 100, 100);

        Assertions.assertNotNull(academyUnit);

        return academyUnit;
    }

    /**
     * Runs ticks of a game.
     *
     * @param game  the game
     * @param count the number of ticks
     */
    void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }
}

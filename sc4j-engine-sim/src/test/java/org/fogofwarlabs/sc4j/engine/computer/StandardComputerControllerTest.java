package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that {@link StandardComputerController} builds an economy and attacks on the skirmish content, with default and replaced strategies.
 */
final class StandardComputerControllerTest {
    private static final int MAP_TILES = 40;
    private static final int FRAME_LIMIT = 9000;
    private static final int CROWDED_KEEPERS = 8;
    private static final int RICH_GOLD = 10000;

    /**
     * Counts its decisions and writes the count in the snapshot while its state has a snapshot form in the game.
     */
    private static final class CountingArmyStrategy implements ArmyStrategy, StateHashContributor, SnapshotContributor {
        private int decisions;

        private boolean snapshotForm;

        private CountingArmyStrategy() {
            this.decisions = 0;

            this.snapshotForm = true;
        }

        @Override
        public void decide(@NotNull ComputerContext context) {
            this.decisions++;
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.decisions);
        }

        @Override
        public boolean canSnapshot() {
            return this.snapshotForm;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.decisions);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.decisions = reader.readInt();
        }
    }

    /**
     * Counts its decisions in the state hash without writing them in the snapshot.
     */
    private static final class HashOnlyArmyStrategy implements ArmyStrategy, StateHashContributor {
        private int decisions;

        private HashOnlyArmyStrategy() {
            this.decisions = 0;
        }

        @Override
        public void decide(@NotNull ComputerContext context) {
            this.decisions++;
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.decisions);
        }
    }


    private final @NotNull SkirmishScenario scenario;

    StandardComputerControllerTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void computer_players_build_an_economy_and_send_an_attack_wave() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.NEUTRAL, Team.NONE, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, Team.NONE, 2, this.scenario.getRaiders()))
                .build();
        Game game = Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build(), setup);
        Simulation simulation = new Simulation(game);
        Player player = game.getPlayer(0);

        Unit hall = SkirmishScenario.spawnUnit(game, player, this.scenario.getKeep(), 300, 300);
        Unit mine = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.scenario.getGoldMine(), 300, 140);

        Assertions.assertNotNull(hall);
        Assertions.assertNotNull(mine);

        game.getSystem(HarvestSystem.KEY).setResources(mine, this.scenario.getGold(), 5000);

        Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, game.getPlayer(2), this.scenario.getLodge(), 1000, 1000));

        for (int count = 0; count < 4; count++) {
            Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, player, this.scenario.getKeeper(), 300, 300));
        }

        StandardComputerController controller = (StandardComputerController) game.getSystem(ComputerPlayerSystem.KEY).findController(player);

        Assertions.assertNotNull(controller);

        StandardBuildStrategy build = (StandardBuildStrategy) controller.getBuild();
        StandardArmyStrategy army = (StandardArmyStrategy) controller.getArmy();
        MutablePoint site = new MutablePoint();

        Assertions.assertTrue(build.findBuildSite(controller.getContext(), this.scenario.getKeep(), hall, site));
        Assertions.assertTrue(site.getY() > hall.getPositionY());

        int firstWave = army.getWaveSize();
        StateHash firstWaveHash = new StateHash();

        controller.contributeStateHash(firstWaveHash, StateScope.MACHINE);

        for (int tick = 0; tick < FRAME_LIMIT && army.getWaveSize() == firstWave; tick++) {
            simulation.tick();
        }

        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);
        StateHash nextWaveHash = new StateHash();

        controller.contributeStateHash(nextWaveHash, StateScope.MACHINE);

        Assertions.assertTrue(army.getWaveSize() > firstWave);
        Assertions.assertNotEquals(firstWaveHash.getValue(), nextWaveHash.getValue());
        Assertions.assertTrue(game.getContent().getPlayerTable(UnitType.KIND)
                                  .get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.scenario.getKeeper()) > 4);
        Assertions.assertTrue(this.countWithTag(game, player, table, UnitTag.STRUCTURE) >= 3);
    }

    @Test
    void a_game_replaces_a_strategy_of_the_default_controller() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();
        List<Player> decisions = new ArrayList<>();
        StandardRulesetSettings.Builder settings = this.scenario.createSettings();
        ComputerSettings computerSettings = settings.build().getComputerSettings();
        ArmyStrategy army = context -> decisions.add(context.getPlayer());
        ComputerControllerFactory factory = StandardComputerController.createFactory(computerSettings,
                                                                                     created -> new StandardEconomyStrategy(),
                                                                                     created -> new StandardBuildStrategy(),
                                                                                     StandardResearchStrategy::new,
                                                                                     created -> army);
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), settings.build());

        builder.useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem(factory, SkirmishScenario.DECISION_INTERVAL));

        Game game = Game.create(builder.build(), setup);
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < SkirmishScenario.DECISION_INTERVAL * 2; tick++) {
            simulation.tick();
        }

        StandardComputerController controller = (StandardComputerController) game.getSystem(ComputerPlayerSystem.KEY).findController(game.getPlayer(0));

        Assertions.assertNotNull(controller);
        Assertions.assertFalse(controller.getArmy() instanceof StandardArmyStrategy);
        Assertions.assertEquals(List.of(game.getPlayer(0), game.getPlayer(0)), decisions);
    }

    @Test
    void build_strategy_builds_no_capacity_provider_once_the_provided_capacity_reaches_its_limit() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();
        StandardRulesetSettings settings = this.scenario.createSettings().build();
        Game game = Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), settings).build(), setup);
        Player player = game.getPlayer(0);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        ComputerContext context = new ComputerContext(game, player, settings.getComputerSettings());
        StandardBuildStrategy build = new StandardBuildStrategy();

        Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, player, this.scenario.getKeep(), 300, 300));

        for (int count = 0; count < CROWDED_KEEPERS; count++) {
            Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, player, this.scenario.getKeeper(), 300, 300));
        }

        int provided = economy.getCapacityProvided(player, this.scenario.getSupply(), this.scenario.getWardens());

        economy.setAmount(player, this.scenario.getGold(), RICH_GOLD);
        economy.setCapacityLimit(player, this.scenario.getSupply(), this.scenario.getWardens(), provided);
        context.refresh();
        build.decide(context);

        Assertions.assertEquals(0, context.getCount(this.scenario.getGranary()), "the supply is at its limit");

        economy.setCapacityLimit(player, this.scenario.getSupply(), this.scenario.getWardens(), EconomySystem.NO_CAPACITY_LIMIT);
        context.refresh();
        build.decide(context);

        Assertions.assertEquals(1, context.getCount(this.scenario.getGranary()), "the free supply is below the margin");
    }

    @Test
    void can_snapshot_should_require_every_strategy_to_write_its_state() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();
        StandardRulesetSettings settings = this.scenario.createSettings().build();
        Game game = Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), settings).build(), setup);
        ComputerContext context = new ComputerContext(game, game.getPlayer(0), settings.getComputerSettings());
        CountingArmyStrategy counting = new CountingArmyStrategy();
        StandardComputerController controller = new StandardComputerController(context, new StandardEconomyStrategy(), new StandardBuildStrategy(),
                                                                               new StandardResearchStrategy(context), counting);
        StandardComputerController hashOnly = new StandardComputerController(context, new StandardEconomyStrategy(), new StandardBuildStrategy(),
                                                                             new StandardResearchStrategy(context), new HashOnlyArmyStrategy());

        Assertions.assertTrue(controller.canSnapshot());
        Assertions.assertFalse(hashOnly.canSnapshot());

        counting.snapshotForm = false;

        Assertions.assertFalse(controller.canSnapshot());
    }

    private int countWithTag(@NotNull Game game, @NotNull Player player, @NotNull TypeTable<UnitType> table, @NotNull UnitTag tag) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        int count = 0;

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            UnitType type = unit.findType();

            if (unit.findOwner() == player && type != null && table.has(UnitProperties.TAGS, type, tag)) {
                count++;
            }
        }

        return count;
    }
}

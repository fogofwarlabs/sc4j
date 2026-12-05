package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.table.ContentSettings;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests how a map is put into a new game: the engine default populator applies the map's content settings after the game's initializers, places
 * the resource containers with their resources (an emptied one with its kind and nothing in it) and the start units of every faction through
 * the unit lifecycle, and a game definition can set another populator or none.
 */
final class StandardMapPopulatorTest {
    private static final int MAP_TILES = 24;
    private static final int START_X = 6 * SkirmishScenario.TILE_SIZE;
    private static final int MINE_X = 14 * SkirmishScenario.TILE_SIZE;

    private static final int NEUTRAL_SLOT = 1;
    private static final int MINE_AMOUNT = 700;

    private static final int START_UNIT_COUNT = 1 + 4;

    private final @NotNull SkirmishScenario scenario;

    StandardMapPopulatorTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void the_default_populator_places_containers_and_start_units_after_the_initializers() {
        Game game = Game.create(this.scenario.createDefinition(this.createMap(MINE_AMOUNT)).build(), this.createSetup());
        HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);
        Unit mine = findUnit(game, this.scenario.getGoldMine());

        Assertions.assertNotNull(mine);
        Assertions.assertSame(game.getPlayer(NEUTRAL_SLOT), mine.getOwner());
        Assertions.assertTrue(mine.isComplete());
        Assertions.assertSame(this.scenario.getGold(), harvest.getResourceKind(mine));
        Assertions.assertEquals(MINE_AMOUNT, harvest.getResourceAmount(mine));
        Assertions.assertEquals(1 + START_UNIT_COUNT, countUnits(game));
        Assertions.assertNotNull(findUnit(game, this.scenario.getKeep()));
        Assertions.assertFalse(game.getContent().getPlayerTable(UnitType.KIND)
                                   .get(PlayerProperties.UNIT_AVAILABLE, game.getPlayer(0), this.scenario.getKeeper()));
    }

    @Test
    void an_emptied_container_keeps_its_kind_and_holds_nothing() {
        Game game = Game.create(this.scenario.createDefinition(this.createMap(0)).build(), this.createSetup());
        HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);
        Unit mine = findUnit(game, this.scenario.getGoldMine());

        Assertions.assertNotNull(mine);
        Assertions.assertSame(this.scenario.getGold(), harvest.getResourceKind(mine));
        Assertions.assertEquals(0, harvest.getResourceAmount(mine));
    }

    @Test
    void a_definition_without_populator_puts_nothing_into_the_game() {
        Game game = Game.create(this.scenario.createDefinition(this.createMap(MINE_AMOUNT)).setMapPopulator(MapPopulator.NONE).build(),
                                this.createSetup());

        Assertions.assertEquals(0, countUnits(game));
        Assertions.assertTrue(game.getContent().getPlayerTable(UnitType.KIND)
                                  .get(PlayerProperties.UNIT_AVAILABLE, game.getPlayer(0), this.scenario.getKeeper()));
    }

    private static int countUnits(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        int count = 0;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            count++;
        }

        return count;
    }

    private static @Nullable Unit findUnit(@NotNull Game game, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getType() == type) {
                return unit;
            }
        }

        return null;
    }

    private @NotNull MapModel createMap(int mineAmount) {
        ContentSettings settings = new ContentSettings.Builder().setPlayer(0, this.scenario.getKeeper(), PlayerProperties.UNIT_AVAILABLE, false)
                                                                .build();

        return new MapModel.Builder("populated", SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES))
                .addStartLocation(new StartLocation(0, START_X, START_X))
                .addPreplacedUnit(new PreplacedUnit(this.scenario.getGoldMine(), NEUTRAL_SLOT, MINE_X, MINE_X, this.scenario.getGold(), mineAmount))
                .setContentSettings(settings)
                .build();
    }

    private @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("populated", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, NEUTRAL_SLOT, NEUTRAL_SLOT, null))
                .build();
    }
}

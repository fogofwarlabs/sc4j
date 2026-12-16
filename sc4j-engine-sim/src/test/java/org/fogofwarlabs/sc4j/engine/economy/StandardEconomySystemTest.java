package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.definition.CapacityKindProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the amounts, costs, refunds and capacities of the {@link StandardEconomySystem}.
 */
final class StandardEconomySystemTest {
    private static final @NotNull ResourceKind ORE = new ResourceKind(ContentId.of("test", "ore"));
    private static final @NotNull ResourceKind WOOD = new ResourceKind(ContentId.of("test", "wood"));

    private static final @NotNull CapacityKind SUPPLY = new CapacityKind(ContentId.of("test", "supply"));
    private static final @NotNull CapacityKind HOUSING = new CapacityKind(ContentId.of("test", "housing"));

    private static final @NotNull Faction HUMANS = new Faction(ContentId.of("test", "humans"));
    private static final @NotNull Faction ORCS = new Faction(ContentId.of("test", "orcs"));

    private static final @NotNull UnitType FARM = new UnitType(ContentId.of("test", "farm"));
    private static final @NotNull UnitType FOOTMAN = new UnitType(ContentId.of("test", "footman"));
    private static final @NotNull UnitType GRUNT = new UnitType(ContentId.of("test", "grunt"));

    private static final int FARM_SUPPLY = 8;
    private static final int FARM_HOUSING = 2;
    private static final int SOLDIER_SUPPLY = 2;

    @Test
    void spend_should_take_every_amount_or_nothing() {
        Game game = createGame();
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);
        ResourceCost cost = new ResourceCost.Builder().add(ORE, 50).add(WOOD, 20).build();

        economy.setAmount(first, ORE, 60);
        economy.setAmount(first, WOOD, 10);

        Assertions.assertFalse(economy.canAfford(first, cost));
        Assertions.assertFalse(economy.spend(first, cost));
        Assertions.assertEquals(60, economy.getAmount(first, ORE));

        economy.setAmount(first, WOOD, 25);

        Assertions.assertTrue(economy.spend(first, cost));
        Assertions.assertEquals(10, economy.getAmount(first, ORE));
        Assertions.assertEquals(5, economy.getAmount(first, WOOD));
        Assertions.assertEquals(0, economy.getAmount(second, ORE));

        economy.refund(first, cost);

        Assertions.assertEquals(60, economy.getAmount(first, ORE));
        Assertions.assertEquals(25, economy.getAmount(first, WOOD));
    }

    @Test
    void amounts_change_the_state_hash() {
        Game game = createGame();
        long before = game.computeStateHash();

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(1), WOOD, 1);

        Assertions.assertNotEquals(before, game.computeStateHash());
    }

    @Test
    void get_amount_should_refuse_a_player_or_kind_the_game_does_not_have() {
        Game game = createGame();
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Player first = game.getPlayer(0);

        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> economy.getAmount(new Player(2), ORE));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> economy.getAmount(first, new ResourceKind(ContentId.of("test", "stone"))));
        Assertions.assertThrows(IndexOutOfBoundsException.class,
                                () -> economy.getCapacityUsed(first, SUPPLY, new Faction(ContentId.of("test", "none"))));
        Assertions.assertThrows(IndexOutOfBoundsException.class,
                                () -> economy.getCapacityUsed(first, new CapacityKind(ContentId.of("test", "mana")), null));
    }

    @Test
    void capacity_of_a_kind_per_faction_counts_per_faction_and_of_another_kind_per_player() {
        Game game = createGame();
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Player first = game.getPlayer(0);

        economy.addCapacityProvided(first, FARM, 1);

        Assertions.assertEquals(FARM_SUPPLY, economy.getCapacityProvided(first, SUPPLY, HUMANS));
        Assertions.assertEquals(0, economy.getCapacityProvided(first, SUPPLY, ORCS));
        Assertions.assertEquals(0, economy.getCapacityProvided(first, SUPPLY, null));
        Assertions.assertEquals(FARM_HOUSING, economy.getCapacityProvided(first, HOUSING, null));
        Assertions.assertEquals(FARM_HOUSING, economy.getCapacityProvided(first, HOUSING, ORCS));
        Assertions.assertTrue(economy.hasCapacityFor(first, FOOTMAN));
        Assertions.assertFalse(economy.hasCapacityFor(first, GRUNT));

        economy.addCapacityUsed(first, FOOTMAN, 2);

        Assertions.assertEquals(2 * SOLDIER_SUPPLY, economy.getCapacityUsed(first, SUPPLY, HUMANS));
        Assertions.assertEquals(2, economy.getCapacityUsed(first, HOUSING, null));
        Assertions.assertFalse(economy.hasCapacityFor(first, FOOTMAN), "the housing is full");
        Assertions.assertEquals(0, economy.getCapacityUsed(game.getPlayer(1), HOUSING, null));

        economy.addCapacityUsed(first, FOOTMAN, -1);

        Assertions.assertTrue(economy.hasCapacityFor(first, FOOTMAN));
    }

    private static @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder().useSystem(EconomySystem.KEY, context -> new StandardEconomySystem());
        TypeAmounts<CapacityKind> farmCapacity = new TypeAmounts.Builder<CapacityKind>().add(SUPPLY, FARM_SUPPLY).add(HOUSING, FARM_HOUSING).build();
        TypeAmounts<CapacityKind> footmanCapacity = new TypeAmounts.Builder<CapacityKind>().add(SUPPLY, SOLDIER_SUPPLY).add(HOUSING, 1).build();
        TypeAmounts<CapacityKind> gruntCapacity = TypeAmounts.of(SUPPLY, SOLDIER_SUPPLY);

        builder.getContent().register(ORE);
        builder.getContent().register(WOOD);
        builder.getContent().register(SUPPLY, new TypeDefinition.Builder<>(CapacityKind.KIND).set(CapacityKindProperties.PER_FACTION, true).build());
        builder.getContent().register(HOUSING);
        builder.getContent().register(HUMANS);
        builder.getContent().register(ORCS);
        builder.getContent().register(FARM, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, HUMANS)
                                                                                       .set(UnitProperties.CAPACITY_PROVIDED, farmCapacity)
                                                                                       .build());
        builder.getContent().register(FOOTMAN, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, HUMANS)
                                                                                          .set(UnitProperties.CAPACITY_USED, footmanCapacity)
                                                                                          .build());
        builder.getContent().register(GRUNT, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, ORCS)
                                                                                        .set(UnitProperties.CAPACITY_USED, gruntCapacity)
                                                                                        .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}

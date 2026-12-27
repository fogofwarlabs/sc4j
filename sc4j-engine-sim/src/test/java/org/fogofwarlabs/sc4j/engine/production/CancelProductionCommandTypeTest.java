package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine cancel command: its payload round trip and the cancel of a queue slot or a construction of the issuing player's unit.
 */
final class CancelProductionCommandTypeTest {
    private static final int CANCEL_ID = 3;

    private static final int SOLDIER_COST = 50;
    private static final int TOWER_COST = 80;
    private static final int TOWER_TIME = 30;
    private static final int GOLD = 1000;
    private static final int FULL_REFUND_PERCENT = 100;

    private static final int SITE_X = 200;
    private static final int SITE_Y = 200;

    private static final int UNIT_LIMIT = 8;

    private final @NotNull ResourceKind gold;
    private final @NotNull MotionProfile walker;

    private final @NotNull UnitType soldier;
    private final @NotNull UnitType knight;

    private final @NotNull UnitType barracks;
    private final @NotNull UnitType tower;

    private final @NotNull CancelProductionCommandType cancel;

    CancelProductionCommandTypeTest() {
        this.gold   = new ResourceKind(ContentId.of("test", "gold"));
        this.walker = new MotionProfile(ContentId.of("test", "walker"));

        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.knight  = new UnitType(ContentId.of("test", "knight"));

        this.barracks = new UnitType(ContentId.of("test", "barracks"));
        this.tower    = new UnitType(ContentId.of("test", "tower"));

        this.cancel = new CancelProductionCommandType(CANCEL_ID);
    }

    @Test
    void read_should_return_the_command_that_write_encoded() throws IOException {
        Game game = this.createGame();
        Unit producer = this.createUnit(game, 0, this.barracks);
        CancelProductionCommand command = new CancelProductionCommand(game.getPool(Unit.KIND).createRef(producer),
                                                                      CancelProductionCommandType.MAXIMUM_SLOT);
        CommandOutput output = new CommandOutput();

        this.cancel.write(command, output);

        CancelProductionCommand read = this.cancel.read(new CommandInput(output.toByteArray()));

        Assertions.assertEquals(CancelProductionCommandType.PAYLOAD_LENGTH, output.toByteArray().length);
        Assertions.assertEquals(CANCEL_ID, this.cancel.getId());
        Assertions.assertEquals(command.getProducer(), read.getProducer());
        Assertions.assertEquals(CancelProductionCommandType.MAXIMUM_SLOT, read.getSlot());
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> this.cancel.create(game, new LooseEntry(producer, CancelProductionCommandType.MAXIMUM_SLOT + 1, this.soldier)));
    }

    @Test
    void execute_should_cancel_a_slot_of_the_issuing_players_producer_only() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        ActionRequest request = game.getPlayerActions().getRequest(owner);
        Unit producer = this.createUnit(game, 0, this.barracks);

        production.enqueue(request, producer, this.soldier, OrderTarget.NONE);
        production.enqueue(request, producer, this.knight, OrderTarget.NONE);
        production.enqueue(request, producer, this.soldier, OrderTarget.NONE);

        CancelProductionCommand second = this.cancel.create(game, production.getQueueEntries(producer).get(1));

        this.cancel.execute(game, game.getPlayer(1), second);

        Assertions.assertEquals(3, production.getQueueLength(producer));

        this.cancel.execute(game, owner, second);

        Assertions.assertEquals(2, production.getQueueLength(producer));
        Assertions.assertSame(this.soldier, production.getQueueEntries(producer).get(1).getType());
        Assertions.assertEquals(GOLD - 2 * SOLDIER_COST, game.getSystem(EconomySystem.KEY).getAmount(owner, this.gold));

        this.cancel.execute(game, owner, new CancelProductionCommand(game.getPool(Unit.KIND).createRef(producer), 2));

        Assertions.assertEquals(2, production.getQueueLength(producer), "an empty slot cancels nothing");
    }

    @Test
    void execute_should_cancel_the_construction_of_a_building_with_the_construction_refund() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createUnit(game, 0, this.soldier);
        Unit building = construction.placeBuilding(worker, this.tower, SITE_X, SITE_Y);

        Assertions.assertNotNull(building);
        Assertions.assertTrue(building.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION);
        Assertions.assertEquals(GOLD - TOWER_COST, game.getSystem(EconomySystem.KEY).getAmount(owner, this.gold));

        this.cancel.execute(game, game.getPlayer(1), this.cancel.create(game, building));

        Assertions.assertTrue(game.getPool(Unit.KIND).isAllocated(building.getIndex()));

        this.cancel.execute(game, owner, this.cancel.create(game, building));

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(building.getIndex()));
        Assertions.assertEquals(GOLD, game.getSystem(EconomySystem.KEY).getAmount(owner, this.gold), "the full refund of the mod");
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, owner, this.tower));
    }

    /**
     * Names an entry of a producer's queue that no production system read.
     */
    private static final class LooseEntry implements QueueEntry {
        private final @NotNull Unit producer;
        private final int slot;
        private final @NotNull UnitType type;

        private LooseEntry(@NotNull Unit producer, int slot, @NotNull UnitType type) {
            this.producer = producer;
            this.slot     = slot;
            this.type     = type;
        }

        @Override
        public @NotNull Unit getProducer() {
            return this.producer;
        }

        @Override
        public int getSlot() {
            return this.slot;
        }

        @Override
        public @NotNull UnitType getType() {
            return this.type;
        }

        @Override
        public @NotNull OrderTarget getTarget() {
            return OrderTarget.NONE;
        }
    }

    private @NotNull Unit createUnit(@NotNull Game game, int playerIndex, @NotNull UnitType type) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(playerIndex), type, 20, 20);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, UNIT_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder()
                        .setConstructionRefundPercent(FULL_REFUND_PERCENT)
                        .build());

        builder.getContent().register(this.gold);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512).build());
        builder.getContent().register(this.soldier, this.createSoldier().build());
        builder.getContent().register(this.knight, this.createSoldier().build());
        builder.getContent().register(this.barracks,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                 .set(UnitProperties.HIT_POINTS, 10)
                                                                                 .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                 .build());
        builder.getContent().register(this.tower,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                 .set(UnitProperties.HIT_POINTS, 10)
                                                                                 .set(UnitProperties.COST, ResourceCost.of(this.gold, TOWER_COST))
                                                                                 .set(UnitProperties.BUILD_TIME, TOWER_TIME)
                                                                                 .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                 .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();
        Game game = Game.create(builder.build(), setup);

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.gold, GOLD);

        return game;
    }

    private @NotNull TypeDefinition.Builder<UnitType> createSoldier() {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                          .set(UnitProperties.HIT_POINTS, 10)
                                                          .set(UnitProperties.COST, ResourceCost.of(this.gold, SOLDIER_COST));
    }
}

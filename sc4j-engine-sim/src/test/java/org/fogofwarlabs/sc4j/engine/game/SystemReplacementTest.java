package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.collision.BlockingHook;
import org.fogofwarlabs.sc4j.engine.collision.CollisionAnswer;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.economy.GatherBehavior;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that the engine default parts work over a mod's own combat, production and harvest systems: the map placement fills the mod's
 * containers, the player actions and the rally points send a unit the mod's production makes, the computer players act through the mod's
 * systems, and the annihilation triggers decide when the mod's combat kills a player's last unit.
 */
final class SystemReplacementTest {
    private static final long SEED = 0x5E_2026_1201L;
    private static final int COMPUTER_TICKS = 400;

    private static final int RALLY_X = 300;
    private static final int RALLY_Y = 300;

    private static final int LETHAL_DAMAGE = 1 << 20;
    private static final int NO_MOUNT = -1;
    private static final int NO_RESOURCE_KIND = 0;

    private static final @NotNull ColumnKey<IntColumn> HIT_POINTS = ColumnKey.ofInt("test.hit-points", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> RESOURCE_KIND = ColumnKey.ofInt("test.resource-kind", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> RESOURCE_AMOUNT = ColumnKey.ofInt("test.resource-amount", 0, ColumnReset.ON_ALLOCATE);

    /**
     * Keeps whole hit points per unit, attacks every enemy in reach with one point of damage and kills through the unit lifecycle.
     */
    private static final class MinimalCombatSystem implements CombatSystem, UnitLifecycleListener {
        private @Nullable Game game;
        private @Nullable IntColumn hitPoints;

        private MinimalCombatSystem() {
            this.game      = null;
            this.hitPoints = null;
        }

        @Override
        public void declareColumns(@NotNull ColumnRegistrar registrar) {
            registrar.addColumn(Unit.KIND, HIT_POINTS);
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game      = game;
            this.hitPoints = game.getPool(Unit.KIND).getColumn(HIT_POINTS);
        }

        @Override
        public void onSpawned(@NotNull Unit unit) {
            this.setHitPoints(unit, this.getMaximumHitPoints(unit));
        }

        @Override
        public int getHitPoints(@NotNull Unit unit) {
            return requireValue(this.hitPoints).get(unit.getIndex());
        }

        @Override
        public int getMaximumHitPoints(@NotNull Unit unit) {
            UnitType type = unit.getType();

            return type != null ? requireValue(this.game).getContent().getTable(UnitType.KIND).get(UnitProperties.HIT_POINTS, type) : 0;
        }

        @Override
        public void setHitPoints(@NotNull Unit unit, int hitPoints) {
            requireValue(this.hitPoints).set(unit.getIndex(), hitPoints);
        }

        @Override
        public int getKillCount(@NotNull Unit unit) {
            return 0;
        }

        @Override
        public boolean canAttack(@NotNull Unit unit, @Nullable Unit targetUnit) {
            Player owner = unit.getOwner();
            Player targetOwner = targetUnit != null ? targetUnit.getOwner() : null;

            return owner != null && targetOwner != null && requireValue(this.game).getRelations().isEnemy(owner, targetOwner);
        }

        @Override
        public boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit) {
            return true;
        }

        @Override
        public int getTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit) {
            return NO_MOUNT;
        }

        @Override
        public @Nullable Unit findTarget(@NotNull Unit unit) {
            return null;
        }

        @Override
        public int getMountCount(@NotNull Unit unit) {
            return 0;
        }

        @Override
        public @Nullable WeaponType getWeapon(@NotNull Unit unit, int mountIndex) {
            return null;
        }

        @Override
        public int getRemainingCooldown(@NotNull Unit unit, int mountIndex) {
            return 0;
        }

        @Override
        public boolean fireWeapon(@NotNull Unit unit, @NotNull Unit targetUnit) {
            if (!this.canAttack(unit, targetUnit)) {
                return false;
            }

            this.dealDamage(targetUnit, 1, unit);

            return true;
        }

        @Override
        public boolean fireWeapon(@NotNull Unit unit, int mountIndex, @NotNull Unit targetUnit) {
            return this.fireWeapon(unit, targetUnit);
        }

        @Override
        public boolean pursueTarget(@NotNull Unit unit, @NotNull Unit targetUnit) {
            return false;
        }

        @Override
        public void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable Unit attackerUnit) {
            int left = this.getHitPoints(targetUnit) - amount;

            this.setHitPoints(targetUnit, Math.max(0, left));

            if (left <= 0) {
                requireValue(this.game).getUnitLifecycle().remove(targetUnit, RemovalCause.DEATH);
            }
        }

        @Override
        public void dealWeaponDamage(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
            this.dealDamage(targetUnit, 1, attackerUnit);
        }
    }

    /**
     * Makes a unit at once at its producer when it is queued, free of cost, and sends it to the producer's rally point; it has no queue.
     */
    private static final class InstantProductionSystem implements ProductionSystem, TickPhase {
        private @Nullable Game game;
        private @Nullable RallyPoints rallyPoints;

        private int madeCount;

        private InstantProductionSystem() {
            this.game        = null;
            this.rallyPoints = null;

            this.madeCount = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game        = game;
            this.rallyPoints = game.getSystem(RallyPoints.KEY);
        }

        @Override
        public int getQueueCapacity(@NotNull Unit producer) {
            return 1;
        }

        @Override
        public int getQueueLength(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public @NotNull UnitType getQueuedType(@NotNull Unit producer, int slot) {
            throw Exceptions.newIndexOutOfBoundsException("No queue entry {0}; the queue is empty.", slot);
        }

        @Override
        public boolean isQueueStarted(@NotNull Unit producer) {
            return false;
        }

        @Override
        public int getQueueRemainingTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public int getQueueTotalTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public boolean isWaitingForCapacity(@NotNull Unit producer) {
            return false;
        }

        @Override
        public @NotNull ResourceCost getCost(@NotNull UnitType type) {
            return ResourceCost.NONE;
        }

        @Override
        public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
            return TypeAmounts.empty();
        }

        @Override
        public @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type) {
            return producer.getOwner() != null && producer.isComplete() ? ActionVerdict.ALLOWED : ActionVerdict.NOT_OWNED;
        }

        @Override
        public @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type) {
            return ActionVerdict.ALLOWED;
        }

        @Override
        public @NotNull ActionVerdict enqueueUnit(@NotNull Unit producer, @NotNull UnitType type) {
            Player owner = producer.getOwner();
            ActionVerdict verdict = this.checkTraining(producer, type);

            if (!verdict.isAllowed() || owner == null) {
                return verdict;
            }

            Unit unit = requireValue(this.game).getUnitLifecycle().spawn(owner, type, producer.getPositionX(), producer.getPositionY());

            if (unit != null) {
                requireValue(this.game).getUnitLifecycle().complete(unit);
                requireValue(this.rallyPoints).sendToRallyPoint(producer, unit);
                this.madeCount++;
            }

            return verdict;
        }

        @Override
        public boolean cancel(@NotNull Unit producer, int slot) {
            return false;
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * Holds the resources of containers in two unit columns: a harvest view without gathering trips, so the engine default gather and return
     * orders do nothing. Harvesting workers do not block each other.
     */
    private static final class MinimalHarvestSystem implements HarvestSystem, BlockingHook {
        private @Nullable Game game;
        private @Nullable IntColumn kinds;
        private @Nullable IntColumn amounts;

        private MinimalHarvestSystem() {
            this.game    = null;
            this.kinds   = null;
            this.amounts = null;
        }

        @Override
        public void declareColumns(@NotNull ColumnRegistrar registrar) {
            registrar.addColumn(Unit.KIND, RESOURCE_KIND);
            registrar.addColumn(Unit.KIND, RESOURCE_AMOUNT);
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game    = game;
            this.kinds   = game.getPool(Unit.KIND).getColumn(RESOURCE_KIND);
            this.amounts = game.getPool(Unit.KIND).getColumn(RESOURCE_AMOUNT);
        }

        @Override
        public void setResources(@NotNull Unit container, @NotNull ResourceKind kind, int amount) {
            requireValue(this.kinds).set(container.getIndex(),
                                         requireValue(this.game).getContent().getDefinition().getTypes(ResourceKind.KIND).indexOf(kind) + 1);
            requireValue(this.amounts).set(container.getIndex(), amount);
        }

        @Override
        public @Nullable ResourceKind getResourceKind(@NotNull Unit container) {
            int value = requireValue(this.kinds).get(container.getIndex());

            return value != NO_RESOURCE_KIND ? requireValue(this.game).getContent().getDefinition().getTypes(ResourceKind.KIND).get(value - 1) : null;
        }

        @Override
        public int getResourceAmount(@NotNull Unit container) {
            return requireValue(this.amounts).get(container.getIndex());
        }

        @Override
        public @Nullable ResourceKind getCarriedKind(@NotNull Unit worker) {
            return null;
        }

        @Override
        public int getCarriedAmount(@NotNull Unit worker) {
            return 0;
        }

        @Override
        public @Nullable Unit findResourceContainer(@Nullable ResourceKind kind, int x, int y, int range) {
            EntityPool<Unit> pool = requireValue(this.game).getPool(Unit.KIND);

            for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
                if (this.getResourceAmount(unit) > 0) {
                    return unit;
                }
            }

            return null;
        }

        @Override
        public @Nullable Unit findDropOff(@NotNull Unit worker) {
            return null;
        }

        @Override
        public @Nullable Unit getGatherTarget(@NotNull Unit worker) {
            return null;
        }

        @Override
        public boolean isInReach(@NotNull Unit worker, @NotNull Unit target) {
            return true;
        }

        @Override
        public @NotNull CollisionAnswer answerBlocking(@NotNull Unit unit, @NotNull Unit otherUnit) {
            return CollisionAnswer.NONE;
        }
    }

    private static <T> @NotNull T requireValue(@Nullable T value) {
        Assertions.assertNotNull(value);

        return value;
    }

    private final @NotNull SkirmishScenario scenario;

    SystemReplacementTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void standard_parts_work_over_mod_combat_production_and_harvest() throws IOException {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        Player wardens = game.getPlayer(0);
        Player raiders = game.getPlayer(1);
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());
        Unit mine = this.findUnit(game, game.getPlayer(2), this.scenario.getGoldMine());
        InstantProductionSystem production = (InstantProductionSystem) game.getSystem(ProductionSystem.KEY);
        PlayerActions actions = game.getPlayerActions();

        Assertions.assertTrue(game.getSystem(HarvestSystem.KEY).getResourceAmount(mine) > 0, "the map placement fills the mod's containers");
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.setRallyPoint(actions.getRequest(raiders), keep, RALLY_X, RALLY_Y));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.setRallyPoint(actions.getRequest(wardens), keep, RALLY_X, RALLY_Y));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.train(actions.getRequest(wardens), keep, this.scenario.getKeeper()));

        Unit trained = this.findLastUnit(game, wardens, this.scenario.getKeeper());

        Assertions.assertSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).getOrderType(trained),
                              "the made unit goes to the rally point");
        Assertions.assertEquals(RALLY_X, game.getSystem(OrderSystem.KEY).getOrderTargetX(trained));

        int made = production.madeCount;

        for (int tick = 0; tick < COMPUTER_TICKS; tick++) {
            simulation.tick();
        }

        Assertions.assertTrue(production.madeCount > made, "the computer players train through the mod's production");

        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Unit unit = units.getFirstUsed();

        while (unit != null) {
            Unit next = units.getNextUsed(unit);

            if (unit.getOwner() == raiders) {
                game.getSystem(CombatSystem.KEY).dealDamage(unit, LETHAL_DAMAGE, null);
            }

            unit = next;
        }

        simulation.tick();
        simulation.tick();

        Assertions.assertSame(PlayerOutcome.DEFEAT, game.getOutcome().getOutcome(raiders), "the triggers see the mod's kills");
        Assertions.assertSame(PlayerOutcome.VICTORY, game.getOutcome().getOutcome(wardens));
    }

    @Test
    void a_harvest_view_without_trips_refuses_the_trip_operations() throws IOException {
        Game game = this.createGame();
        HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);

        Assertions.assertNull(harvest.findTrips());
        Assertions.assertThrows(IllegalStateException.class, harvest::requireTrips);
        Assertions.assertThrows(IllegalStateException.class, () -> new GatherBehavior(harvest, this.scenario.getMove(), 0));
    }

    private @NotNull Game createGame() throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents.length, contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .setSeed(SEED)
                .build();
        GameDefinition definition = this.scenario.createDefinition(map, StandardTriggerUtils.createAnnihilation())
                                                 .useSystem(CombatSystem.KEY, context -> new MinimalCombatSystem())
                                                 .useSystem(ProductionSystem.KEY, context -> new InstantProductionSystem())
                                                 .useSystem(HarvestSystem.KEY, context -> new MinimalHarvestSystem())
                                                 .build();

        return Game.create(definition, setup);
    }

    private @NotNull Unit findUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == owner && unit.getType() == type) {
                return unit;
            }
        }

        return Assertions.fail("No " + type + " of " + owner);
    }

    private @NotNull Unit findLastUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Unit last = null;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == owner && unit.getType() == type && (last == null || unit.getIndex() > last.getIndex())) {
                last = unit;
            }
        }

        return requireValue(last);
    }
}

package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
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
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitSpawnedEvent;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.StopBehavior;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.QueueEntry;
import org.fogofwarlabs.sc4j.engine.production.UnitProducedEvent;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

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
    private static final int NO_RESOURCE_KIND = 0;

    private static final @NotNull ColumnKey<IntColumn> HIT_POINTS = ColumnKey.ofInt("test.hit-points", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> RESOURCE_KIND = ColumnKey.ofInt("test.resource-kind", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> RESOURCE_AMOUNT = ColumnKey.ofInt("test.resource-amount", 0, ColumnReset.ON_ALLOCATE);

    /**
     * Keeps whole hit points per unit, gives units no weapon mounts and kills through the unit lifecycle.
     */
    private static final class MinimalCombatSystem implements CombatSystem {
        private final @NotNull DamageCredit credit;

        private @Nullable Game game;
        private @Nullable IntColumn hitPoints;

        private MinimalCombatSystem() {
            this.credit = new DamageCredit();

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

            game.getEvents().addListener(UnitSpawnedEvent.TYPE, this::onUnitSpawned);
        }

        private void onUnitSpawned(@NotNull UnitSpawnedEvent event) {
            Unit unit = event.getUnit();

            this.setHitPoints(unit, this.getMaximumHitPoints(unit));
        }

        @Override
        public int getHitPoints(@NotNull Unit unit) {
            return requireValue(this.hitPoints).get(unit.getIndex());
        }

        @Override
        public int getMaximumHitPoints(@NotNull Unit unit) {
            UnitType type = unit.findType();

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
            Player owner = unit.findOwner();
            Player targetOwner = targetUnit != null ? targetUnit.findOwner() : null;

            return owner != null && targetOwner != null && requireValue(this.game).getRelations().isEnemy(owner, targetOwner);
        }

        @Override
        public boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit) {
            return true;
        }

        @Override
        public @Nullable WeaponMount findTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit) {
            return null;
        }

        @Override
        public @Nullable Unit findTarget(@NotNull Unit unit) {
            return null;
        }

        @Override
        public @NotNull List<@NotNull WeaponMount> getMounts(@NotNull Unit unit) {
            return List.of();
        }

        @Override
        public int getRemainingCooldown(@NotNull Unit unit, @NotNull WeaponMount mount) {
            throw Exceptions.newIllegalArgumentException("The unit {0} has no weapon mounts.", unit);
        }

        @Override
        public void setRemainingCooldown(@NotNull Unit unit, @NotNull WeaponMount mount, int ticks) {
            throw Exceptions.newIllegalArgumentException("The unit {0} has no weapon mounts.", unit);
        }

        @Override
        public boolean fireWeapon(@NotNull Unit unit, @NotNull WeaponMount mount, @NotNull Unit targetUnit) {
            return false;
        }

        @Override
        public void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable DamageCredit credit) {
            int left = this.getHitPoints(targetUnit) - amount;

            this.setHitPoints(targetUnit, Math.max(0, left));

            if (left <= 0) {
                requireValue(this.game).getUnitLifecycle().remove(targetUnit, RemovalCause.DEATH, credit);
            }
        }

        @Override
        public void dealWeaponDamage(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
            this.credit.set(attackerUnit, attackerUnit != null ? attackerUnit.findOwner() : null, weapon);
            this.dealDamage(targetUnit, 1, this.credit);
        }
    }

    /**
     * Makes a unit at once at its producer when it is queued, free of cost, and announces it ({@link UnitProducedEvent}), on which the rally
     * points send it to the producer's rally point; it has no queue.
     */
    private static final class InstantProductionSystem implements ProductionSystem, TickPhase {
        private @Nullable Game game;
        private @Nullable EventChannel<UnitProducedEvent> produced;

        private int madeCount;

        private InstantProductionSystem() {
            this.game     = null;
            this.produced = null;

            this.madeCount = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game     = game;
            this.produced = game.getEvents().getChannel(UnitProducedEvent.TYPE);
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
        public @NotNull List<@NotNull QueueEntry> getQueueEntries(@NotNull Unit producer) {
            return List.of();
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
        public void setQueueRemainingTime(@NotNull Unit producer, int time) {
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
        public boolean isOffered(@NotNull Unit producer, @NotNull UnitType type) {
            return producer.findOwner() != null;
        }

        @Override
        public @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type) {
            return producer.findOwner() != null && producer.isComplete() ? ActionVerdict.ALLOWED : ActionVerdict.NOT_OWNED;
        }

        @Override
        public @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type) {
            return ActionVerdict.ALLOWED;
        }

        @Override
        public @NotNull ActionVerdict enqueue(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type,
                                              @NotNull OrderTarget target) {
            Player owner = producer.findOwner();
            ActionVerdict verdict = this.checkTraining(producer, type);

            if (request.isPreview() || !verdict.isAllowed() || owner == null) {
                return verdict;
            }

            Unit unit = requireValue(this.game).getUnitLifecycle().spawn(owner, type, producer.getPositionX(), producer.getPositionY());

            if (unit != null) {
                EventChannel<UnitProducedEvent> channel = requireValue(this.produced);

                requireValue(this.game).getUnitLifecycle().complete(unit);
                this.madeCount++;

                if (channel.isListened()) {
                    UnitProducedEvent event = channel.prepare();

                    event.set(producer, unit);
                    channel.publish(event);
                }
            }

            return verdict;
        }

        @Override
        public @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry) {
            return ActionVerdict.INVALID_TARGET;
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * Holds the resources of containers in two unit columns: a harvest view without gathering trips, so the engine default gather and return
     * orders do nothing.
     */
    private static final class MinimalHarvestSystem implements HarvestSystem {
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
        public @Nullable ResourceKind findResourceKind(@NotNull Unit container) {
            int value = requireValue(this.kinds).get(container.getIndex());

            return value != NO_RESOURCE_KIND ? requireValue(this.game).getContent().getDefinition().getTypes(ResourceKind.KIND).get(value - 1) : null;
        }

        @Override
        public int getResourceAmount(@NotNull Unit container) {
            return requireValue(this.amounts).get(container.getIndex());
        }

        @Override
        public void setCarried(@NotNull Unit worker, @Nullable ResourceKind kind, int amount) {
            throw Exceptions.newUnsupportedOperationException("The minimal harvest system has no workers.");
        }

        @Override
        public @Nullable ResourceKind findCarriedKind(@NotNull Unit worker) {
            return null;
        }

        @Override
        public int getCarriedAmount(@NotNull Unit worker) {
            return 0;
        }

        @Override
        public @Nullable Unit findResourceContainer(@Nullable ResourceKind kind, int x, int y, int range, @NotNull UnitFilter filter) {
            EntityPool<Unit> pool = requireValue(this.game).getPool(Unit.KIND);

            for (Unit unit = pool.findFirstUsed(); unit != null; unit = pool.findNextUsed(unit)) {
                if (this.getResourceAmount(unit) > 0 && filter.accepts(unit)) {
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
        public @Nullable Unit findGatherTarget(@NotNull Unit worker) {
            return null;
        }

        @Override
        public void setGatherTarget(@NotNull Unit worker, @Nullable Unit container) {
            throw Exceptions.newUnsupportedOperationException("The minimal harvest system runs no gathering trips.");
        }

        @Override
        public boolean isInReach(@NotNull Unit worker, @NotNull Unit target) {
            return true;
        }

        @Override
        public boolean gather(@NotNull Unit worker, @NotNull Unit container) {
            throw Exceptions.newUnsupportedOperationException("The minimal harvest system runs no gathering trips.");
        }

        @Override
        public int deliver(@NotNull Unit worker, @NotNull Unit dropOff) {
            throw Exceptions.newUnsupportedOperationException("The minimal harvest system runs no gathering trips.");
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

        Assertions.assertSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).findOrderType(trained),
                              "the made unit goes to the rally point");
        Assertions.assertEquals(RALLY_X, game.getSystem(OrderSystem.KEY).getOrderTargetX(trained));

        int made = production.madeCount;

        for (int tick = 0; tick < COMPUTER_TICKS; tick++) {
            simulation.tick();
        }

        Assertions.assertTrue(production.madeCount > made, "the computer players train through the mod's production");

        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Unit unit = units.findFirstUsed();

        while (unit != null) {
            Unit next = units.findNextUsed(unit);

            if (unit.findOwner() == raiders) {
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
    void a_harvest_view_without_trips_refuses_the_trip_steps_and_filters_its_search() throws IOException {
        Game game = this.createGame();
        HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);
        Unit mine = this.findUnit(game, game.getPlayer(2), this.scenario.getGoldMine());
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());

        Assertions.assertThrows(UnsupportedOperationException.class, () -> harvest.setGatherTarget(keep, mine));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> harvest.gather(keep, mine));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> harvest.deliver(keep, keep));
        Assertions.assertNotNull(harvest.findResourceContainer(null, 0, 0, Integer.MAX_VALUE, UnitFilter.ANY));
        Assertions.assertNull(harvest.findResourceContainer(null, 0, 0, Integer.MAX_VALUE, unit -> false), "the filter rejects every container");
    }

    private @NotNull Game createGame() throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents.length, contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, Team.NONE, 2, null))
                .setSeed(SEED)
                .build();
        StandardOrders orders = this.scenario.createSettings().build().getOrders();
        StandardRulesetSettings settings = this.scenario.createSettings()
                                                        .addTriggers(StandardTriggerUtils.createAnnihilation())
                                                        .setMapTriggers(mapModel -> List.of())
                                                        .addBehaviors((game, behaviors) -> {
                                                            behaviors.register(orders.getType(StandardOrder.GATHER), new StopBehavior());
                                                            behaviors.register(orders.getType(StandardOrder.RETURN_RESOURCES), new StopBehavior());
                                                        })
                                                        .build();
        GameDefinition definition = this.scenario.createDefinition(map, settings)
                                                 .useSystem(CombatSystem.KEY, context -> new MinimalCombatSystem())
                                                 .useSystem(ProductionSystem.KEY, context -> new InstantProductionSystem())
                                                 .useSystem(HarvestSystem.KEY, context -> new MinimalHarvestSystem())
                                                 .build();

        return Game.create(definition, setup);
    }

    private @NotNull Unit findUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() == owner && unit.findType() == type) {
                return unit;
            }
        }

        return Assertions.fail("No " + type + " of " + owner);
    }

    private @NotNull Unit findLastUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Unit last = null;

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() == owner && unit.findType() == type && (last == null || unit.getIndex() > last.getIndex())) {
                last = unit;
            }
        }

        return requireValue(last);
    }
}

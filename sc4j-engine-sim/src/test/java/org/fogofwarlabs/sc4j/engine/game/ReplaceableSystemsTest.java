package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StraightLinePathfinding;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Tests an engine-only game without a mod whose engine systems are registered under their keys, one engine default
 * replaced by a test implementation, with hooks called in registration order inside running tick phases.
 */
final class ReplaceableSystemsTest {
    private static final int FRAME_COUNT = 400;
    private static final long SEED = 0x6a_2026L;
    private static final int UNIT_LIMIT = 12;
    private static final int MAP_SIZE = 256;
    private static final int INCOME = 3;
    private static final int UNIT_COST = 50;

    private static final @NotNull ResourceKind GOLD = new ResourceKind(ContentId.of("test", "gold"));
    private static final @NotNull UnitType WANDERER = new UnitType(ContentId.of("test", "wanderer"));
    private static final @NotNull SystemKey<WorldSystem> WORLD = SystemKey.of("world", WorldSystem.class);
    private static final @NotNull HookPoint<ArrivalHook> ARRIVAL = HookPoint.of("test.arrival", ArrivalHook.class, HookComposition.EVERY_IN_ORDER);
    private static final @NotNull HookPoint<StepHook> STEP = HookPoint.of("test.step", StepHook.class, HookComposition.CHAINED);

    /**
     * Called when a unit reaches its destination.
     */
    private interface ArrivalHook {
        void onArrived(@NotNull Unit unit);
    }

    /**
     * Adjusts the step length of a unit; each hook receives the result of the one before.
     */
    private interface StepHook {
        int adjustStep(@NotNull Unit unit, int step);
    }

    /**
     * Moves the engine units one step per tick straight towards their destination in its own tick phase; calls the
     * step hooks for the step length and the arrival hooks when a unit arrives.
     */
    private static final class GridMovementSystem implements MovementSystem, TickPhase, StateHashContributor {
        private static final int BASE_STEP = 1;
        private static final int DIRECTION_COUNT = 4;

        private @Nullable EntityPool<Unit> units;
        private @Nullable MotionState motion;

        private @Nullable HookList<ArrivalHook> arrivalHooks;
        private @Nullable HookList<StepHook> stepHooks;

        private int @NotNull [] destinationX;
        private int @NotNull [] destinationY;

        private GridMovementSystem() {
            this.units  = null;
            this.motion = null;

            this.arrivalHooks = null;
            this.stepHooks    = null;

            this.destinationX = new int[0];
            this.destinationY = new int[0];
        }

        @Override
        public void declareColumns(@NotNull ColumnRegistrar registrar) {
            MotionState.declareColumns(registrar, Unit.KIND);
        }

        @Override
        public void attach(@NotNull Game game) {
            this.units  = game.getPool(Unit.KIND);
            this.motion = new MotionState(game.getPool(Unit.KIND), game.getContent().getDefinition().getTypes(MotionProfile.KIND),
                                          new DirectionResolution(DIRECTION_COUNT));

            this.arrivalHooks = game.getHooks(ARRIVAL);
            this.stepHooks    = game.getHooks(STEP);

            this.destinationX = new int[game.getPool(Unit.KIND).getCapacity() + 1];
            this.destinationY = new int[game.getPool(Unit.KIND).getCapacity() + 1];
        }

        @Override
        public void place(@NotNull Unit unit, int x, int y) {
            unit.setPosition(x, y);
        }

        @Override
        public void setDestination(@NotNull Unit unit, int x, int y) {
            this.destinationX[unit.getIndex()] = x;
            this.destinationY[unit.getIndex()] = y;
        }

        @Override
        public void setTargetUnit(@NotNull Unit unit, @NotNull Unit targetUnit) {
            this.setDestination(unit, targetUnit.getPositionX(), targetUnit.getPositionY());
        }

        @Override
        public void stop(@NotNull Unit unit) {
            this.setDestination(unit, unit.getPositionX(), unit.getPositionY());
        }

        @Override
        public @NotNull MotionState getMotionState() {
            return requireValue(this.motion);
        }

        @Override
        public void turnTo(@NotNull Unit unit, @NotNull Direction direction) {
        }

        @Override
        public boolean isAtDestination(@NotNull Unit unit) {
            return unit.getPositionX() == this.destinationX[unit.getIndex()] && unit.getPositionY() == this.destinationY[unit.getIndex()];
        }

        @Override
        public void recalculateSpeed(@NotNull Unit unit) {
        }

        @Override
        public void run(@NotNull Game game) {
            EntityPool<Unit> pool = requireValue(this.units);

            for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
                this.step(unit);
            }
        }

        private void step(@NotNull Unit unit) {
            if (this.isAtDestination(unit)) {
                return;
            }

            HookList<StepHook> steps = requireValue(this.stepHooks);
            HookList<ArrivalHook> arrivals = requireValue(this.arrivalHooks);
            int step = BASE_STEP;

            for (int index = 0; index < steps.size(); index++) {
                step = steps.get(index).adjustStep(unit, step);
            }

            unit.setPosition(approach(unit.getPositionX(), this.destinationX[unit.getIndex()], step),
                             approach(unit.getPositionY(), this.destinationY[unit.getIndex()], step));

            if (this.isAtDestination(unit)) {
                for (int index = 0; index < arrivals.size(); index++) {
                    arrivals.get(index).onArrived(unit);
                }
            }
        }

        private static int approach(int value, int target, int step) {
            return value < target ? Math.min(value + step, target) : Math.max(value - step, target);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mixArray(this.destinationX);
            hash.mixArray(this.destinationY);
        }
    }

    /**
     * Holds one amount per player and resource kind; capacity is not used by the test world and stays {@code 0}.
     */
    private static final class LedgerEconomySystem implements EconomySystem, StateHashContributor {
        private @NotNull TypeRegistry<ResourceKind> resourceKinds;
        private int resourceKindCount;
        private int @NotNull [] amounts;

        private LedgerEconomySystem() {
            this.resourceKinds     = new TypeRegistry<>("resource kind");
            this.resourceKindCount = 0;
            this.amounts           = new int[0];
        }

        @Override
        public void attach(@NotNull Game game) {
            this.resourceKinds     = game.getContent().getDefinition().getTypes(ResourceKind.KIND);
            this.resourceKindCount = this.resourceKinds.getCount();
            this.amounts           = new int[game.getPlayerCount() * this.resourceKindCount];
        }

        @Override
        public int getAmount(@NotNull Player player, @NotNull ResourceKind resourceKind) {
            return this.amounts[player.getIndex() * this.resourceKindCount + this.resourceKinds.indexOf(resourceKind)];
        }

        @Override
        public void setAmount(@NotNull Player player, @NotNull ResourceKind resourceKind, int amount) {
            this.amounts[player.getIndex() * this.resourceKindCount + this.resourceKinds.indexOf(resourceKind)] = amount;
        }

        @Override
        public boolean canAfford(@NotNull Player player, @NotNull ResourceCost cost) {
            for (int index = 0; index < cost.getCount(); index++) {
                if (this.getAmount(player, cost.getKind(index)) < cost.getAmount(index)) {
                    return false;
                }
            }

            return true;
        }

        @Override
        public boolean spend(@NotNull Player player, @NotNull ResourceCost cost) {
            if (!this.canAfford(player, cost)) {
                return false;
            }

            this.refund(player, negate(cost));

            return true;
        }

        @Override
        public void refund(@NotNull Player player, @NotNull ResourceCost cost) {
            for (int index = 0; index < cost.getCount(); index++) {
                ResourceKind kind = cost.getKind(index);

                this.setAmount(player, kind, this.getAmount(player, kind) + cost.getAmount(index));
            }
        }

        private static @NotNull ResourceCost negate(@NotNull ResourceCost cost) {
            ResourceCost.Builder builder = new ResourceCost.Builder();

            for (int index = 0; index < cost.getCount(); index++) {
                builder.add(cost.getKind(index), -cost.getAmount(index));
            }

            return builder.build();
        }

        @Override
        public int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
            return 0;
        }

        @Override
        public int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
            return 0;
        }

        @Override
        public void addCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change) {
        }

        @Override
        public void addCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change) {
        }

        @Override
        public void addCapacityProvided(@NotNull Player player, @NotNull UnitType type, int count) {
        }

        @Override
        public void addCapacityUsed(@NotNull Player player, @NotNull UnitType type, int count) {
        }

        @Override
        public boolean hasCapacityFor(@NotNull Player player, @NotNull UnitType type) {
            return true;
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mixArray(this.amounts);
        }
    }

    /**
     * Pays every player an income, buys a unit at a random place when a player can afford it and gives a unit that
     * arrived in an earlier movement phase a new random destination.
     */
    private static final class WorldSystem implements GameSystem, TickPhase {
        private final int playerCount;
        private final @NotNull ResourceCost unitCost;

        private @Nullable EntityPool<Unit> units;
        private @Nullable MovementSystem movement;
        private @Nullable EconomySystem economy;
        private @Nullable DeterministicRandom random;

        private WorldSystem(@NotNull GameSetup setup) {
            this.playerCount = setup.getPlayers().size();
            this.unitCost    = ResourceCost.of(GOLD, UNIT_COST);

            this.units    = null;
            this.movement = null;
            this.economy  = null;
            this.random   = null;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.units    = game.getPool(Unit.KIND);
            this.movement = game.getSystem(MovementSystem.KEY);
            this.economy  = game.getSystem(EconomySystem.KEY);
            this.random   = game.getRandom();
        }

        @Override
        public void run(@NotNull Game game) {
            EntityPool<Unit> pool = requireValue(this.units);
            MovementSystem moving = requireValue(this.movement);
            EconomySystem bank = requireValue(this.economy);
            DeterministicRandom generator = requireValue(this.random);

            for (int index = 0; index < this.playerCount; index++) {
                Player player = game.getPlayer(index);

                bank.setAmount(player, GOLD, bank.getAmount(player, GOLD) + INCOME);

                if (pool.getAllocatedCount() < pool.getCapacity() && bank.spend(player, this.unitCost)) {
                    int positionX = generator.nextRange(0, MAP_SIZE - 1);
                    int positionY = generator.nextRange(0, MAP_SIZE - 1);
                    Unit unit = game.getUnitLifecycle().spawn(player, WANDERER, positionX, positionY);

                    if (unit != null) {
                        this.giveDestination(unit);
                    }
                }
            }

            for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
                if (moving.isAtDestination(unit)) {
                    this.giveDestination(unit);
                }
            }
        }

        private void giveDestination(@NotNull Unit unit) {
            DeterministicRandom generator = requireValue(this.random);

            requireValue(this.movement).setDestination(unit, generator.nextRange(0, MAP_SIZE - 1), generator.nextRange(0, MAP_SIZE - 1));
        }
    }

    /**
     * Records the arrivals it sees under its name; it is also a system and records when it is attached.
     */
    private static final class RecordingArrivalHook implements ArrivalHook, GameSystem {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> log;

        private RecordingArrivalHook(@NotNull String name, @NotNull List<@NotNull String> log) {
            this.name = name;
            this.log  = log;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.log.add(this.name + ":attach:" + game.getSystems().isAttached());
        }

        @Override
        public void onArrived(@NotNull Unit unit) {
            this.log.add(this.name + ":" + unit.getIndex());
        }
    }

    private static <T> @NotNull T requireValue(@Nullable T value) {
        Assertions.assertNotNull(value, "The system is not attached.");

        return value;
    }

    @Test
    void engine_systems_resolve_at_creation_and_a_replaced_default_keeps_its_position() {
        Game game = createGame(builder -> {
        });

        Assertions.assertInstanceOf(LedgerEconomySystem.class, game.getSystem(EconomySystem.KEY));
        Assertions.assertInstanceOf(GridMovementSystem.class, game.getSystem(MovementSystem.KEY));
        Assertions.assertSame(EconomySystem.KEY, game.getSystems().getKey(0));
        Assertions.assertSame(game.getSystem(EconomySystem.KEY), game.getSystems().get(EconomySystem.KEY));
        Assertions.assertTrue(game.hasSystem(MovementSystem.KEY));
        Assertions.assertInstanceOf(StraightLinePathfinding.class, game.getSystem(PathfindingSystem.KEY), "the default of a left-out system");
        Assertions.assertFalse(game.hasSystem(CombatSystem.KEY));
        Assertions.assertThrows(IllegalStateException.class, () -> game.getSystem(CombatSystem.KEY));
        Assertions.assertTrue(game.getHooks(ARRIVAL).isEmpty());
    }

    @Test
    void hooks_run_in_registration_order_after_the_systems_attach() {
        List<String> log = new ArrayList<>();
        Game game = createGame(builder -> builder.addHook(ARRIVAL, context -> new RecordingArrivalHook("first", log))
                                                 .addHook(STEP, context -> (unit, step) -> step + 1)
                                                 .addHook(ARRIVAL, context -> new RecordingArrivalHook("second", log))
                                                 .addHook(STEP, context -> (unit, step) -> step * 2));

        Assertions.assertEquals(List.of("first:attach:true", "second:attach:true"), log);
        Assertions.assertEquals(2, game.getHooks(ARRIVAL).size());
        Assertions.assertEquals(4, applySteps(game.getHooks(STEP)), "(1 + 1) * 2 in registration order");

        runTicks(game, FRAME_COUNT);

        List<String> arrivals = log.subList(2, log.size());

        Assertions.assertFalse(arrivals.isEmpty(), "no unit arrived");
        Assertions.assertEquals(0, arrivals.size() % 2);

        for (int index = 0; index < arrivals.size(); index += 2) {
            String unit = arrivals.get(index).substring("first:".length());

            Assertions.assertEquals("first:" + unit, arrivals.get(index));
            Assertions.assertEquals("second:" + unit, arrivals.get(index + 1));
        }
    }

    @Test
    void hooks_that_do_nothing_leave_the_state_hash_unchanged() {
        long[] withoutHooks = runTicks(createGame(builder -> {
        }), FRAME_COUNT);
        long[] withIdleHooks = runTicks(createGame(builder -> builder.addHook(ARRIVAL, context -> unit -> {
                                                                     })
                                                                     .addHook(STEP, context -> (unit, step) -> step)), FRAME_COUNT);
        long[] withLongerSteps = runTicks(createGame(builder -> builder.addHook(STEP, context -> (unit, step) -> step + 1)), FRAME_COUNT);

        Assertions.assertArrayEquals(withoutHooks, withIdleHooks);
        Assertions.assertNotEquals(withoutHooks[FRAME_COUNT - 1], withLongerSteps[FRAME_COUNT - 1]);
        Assertions.assertTrue(Arrays.stream(withoutHooks).distinct().count() > FRAME_COUNT / 2, "the hash hardly changes");
    }

    private static int applySteps(@NotNull HookList<StepHook> hooks) {
        Unit unit = new Unit(1);
        int step = 1;

        for (int index = 0; index < hooks.size(); index++) {
            step = hooks.get(index).adjustStep(unit, step);
        }

        return step;
    }

    private static @NotNull Game createGame(@NotNull Consumer<GameDefinition.@NotNull Builder> hooks) {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                                                                     .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                                                                     .useSystem(MovementSystem.KEY, context -> new GridMovementSystem())
                                                                     .useSystem(WORLD, context -> new WorldSystem(context.getSetup()))
                                                                     .useSystem(EconomySystem.KEY, context -> new LedgerEconomySystem())
                                                                     .addTickPhase(WORLD)
                                                                     .addTickPhase(MovementSystem.KEY, movement -> (GridMovementSystem) movement);

        builder.getContent().register(GOLD);
        builder.getContent().register(WANDERER);
        hooks.accept(builder);

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, null))
                .setSeed(SEED)
                .build();

        return Game.create(builder.build(), setup);
    }

    private static long @NotNull [] runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);
        long[] hashes = new long[count];

        for (int index = 0; index < count; index++) {
            simulation.tick();

            hashes[index] = game.computeStateHash();
        }

        return hashes;
    }
}

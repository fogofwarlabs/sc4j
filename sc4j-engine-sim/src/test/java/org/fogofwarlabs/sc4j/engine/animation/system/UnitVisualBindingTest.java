package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.combat.WeaponFiredEvent;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the animation the unit visual binding selects for moving, constructing, attacking and idle units, a unit type without visual, and the
 * attack of a binding with an attack time.
 */
final class UnitVisualBindingTest {
    private static final int MAP_TILES = 40;
    private static final int TICK_LIMIT = 600;
    private static final int MOVE_DISTANCE = 96;
    private static final int ATTACK_TIME = 5;
    private static final int NO_SHOT = -1;

    private static @NotNull Unit spawnUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, owner, type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static void assertAnimation(@NotNull VisualState state, @NotNull Unit unit, @NotNull AnimationKind kind, int frame) {
        Assertions.assertSame(kind, state.findAnimationKind(unit), () -> "animation of unit " + unit.getIndex());
        Assertions.assertEquals(frame, state.getFrame(unit), () -> "frame of unit " + unit.getIndex());
        Assertions.assertTrue(state.isRunning(unit));
    }

    private final @NotNull SkirmishScenario scenario;

    UnitVisualBindingTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void units_show_the_animation_of_their_activity() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        VisualState state = game.getSystem(AnimationSystem.KEY).findVisuals(Unit.KIND);
        MotionState motion = game.getSystem(MovementSystem.KEY).findMotionState();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Player wardens = game.getPlayer(0);
        OrderType move = this.scenario.getMove();
        Unit idle = spawnUnit(game, wardens, this.scenario.getKeeper(), 300, 300);
        Unit walker = spawnUnit(game, wardens, this.scenario.getKeeper(), 300, 500);
        Unit scout = spawnUnit(game, wardens, this.scenario.getScout(), 100, 100);
        Unit spearman = spawnUnit(game, wardens, this.scenario.getSpearman(), 900, 300);
        Unit brute = spawnUnit(game, game.getPlayer(1), this.scenario.getBrute(), 930, 300);
        Unit keep = game.getUnitLifecycle().spawn(wardens, this.scenario.getKeep(), 600, 900);

        Assertions.assertNotNull(state);
        Assertions.assertNotNull(keep);

        game.getUnitLifecycle().beginConstruction(keep);
        orders.assignOrder(walker, move, OrderTarget.ofPoint(300 + MOVE_DISTANCE, 500));

        for (int tick = 0; tick < TICK_LIMIT && (motion.getCurrentSpeed(walker) == 0 || orders.findOrderTargetUnit(spearman) != brute); tick++) {
            simulation.tick();
        }

        Assertions.assertSame(brute, orders.findOrderTargetUnit(spearman));
        Assertions.assertEquals(UnitLifecycleState.UNDER_CONSTRUCTION, keep.getLifecycleState());
        assertAnimation(state, walker, AnimationKind.WALK, SkirmishScenario.WALK_FRAME);
        assertAnimation(state, keep, AnimationKind.CONSTRUCT, SkirmishScenario.CONSTRUCT_FRAME);
        assertAnimation(state, spearman, AnimationKind.ATTACK, SkirmishScenario.ATTACK_FRAME);
        assertAnimation(state, idle, AnimationKind.IDLE, SkirmishScenario.IDLE_FRAME);
        Assertions.assertSame(this.scenario.getFigure(), state.findVisualType(idle));
        Assertions.assertNull(state.findVisualType(scout));
        Assertions.assertNull(state.findAnimationKind(scout));
        Assertions.assertFalse(state.isRunning(scout));

        for (int tick = 0; tick < TICK_LIMIT && (motion.getCurrentSpeed(walker) > 0 || orders.findOrderType(walker) == move); tick++) {
            simulation.tick();
        }

        assertAnimation(state, walker, AnimationKind.IDLE, SkirmishScenario.IDLE_FRAME);
    }

    @Test
    void a_binding_with_an_attack_time_plays_the_attack_only_after_each_shot() {
        int[] shotTick = {NO_SHOT};
        UnitType spearmanType = this.scenario.getSpearman();
        GameInitializer shots = created -> created.getEvents().addListener(WeaponFiredEvent.TYPE, event -> {
            if (event.getAttackerUnit().findType() == spearmanType) {
                shotTick[0] = created.getTick();
            }
        });
        Game game = this.createGame(new UnitVisualBinding(ATTACK_TIME), shots);
        Simulation simulation = new Simulation(game);
        VisualState state = game.getSystem(AnimationSystem.KEY).findVisuals(Unit.KIND);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit spearman = spawnUnit(game, game.getPlayer(0), spearmanType, 900, 300);
        Unit brute = spawnUnit(game, game.getPlayer(1), this.scenario.getBrute(), 930, 300);
        int attackTicks = 0;
        int standingTicks = 0;

        Assertions.assertNotNull(state);

        for (int tick = 0; tick < TICK_LIMIT && brute.getLifecycleState() == UnitLifecycleState.COMPLETE; tick++) {
            simulation.tick();

            if (brute.getLifecycleState() != UnitLifecycleState.COMPLETE || orders.findOrderTargetUnit(spearman) != brute || shotTick[0] == NO_SHOT) {
                continue;
            }

            int ranTick = game.getTick() - 1;
            boolean afterShot = ranTick - shotTick[0] < ATTACK_TIME;

            AnimationKind expected = afterShot ? AnimationKind.ATTACK : AnimationKind.IDLE;

            Assertions.assertSame(expected, state.findAnimationKind(spearman), "animation at tick " + ranTick);

            if (afterShot) {
                attackTicks++;
            } else {
                standingTicks++;
            }
        }

        Assertions.assertTrue(attackTicks > 0, "the spearman attacks after its shots");
        Assertions.assertTrue(standingTicks > 0, "the spearman stands between its shots");
    }

    private @NotNull Game createGame() {
        return this.createGame(new UnitVisualBinding(), game -> {
        });
    }

    private @NotNull Game createGame(@NotNull UnitVisualBinding binding, @NotNull GameInitializer initializer) {
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                                      .useSystem(AnimationSystem.KEY,
                                                                 context -> new StandardAnimationSystem.Builder().addBinding(binding).build())
                                                      .addTickPhase(AnimationSystem.KEY)
                                                      .addInitializer(initializer);
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();

        return Game.create(builder.build(), setup);
    }
}

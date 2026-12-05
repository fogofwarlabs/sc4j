package org.fogofwarlabs.sc4j.engine.animation.system;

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
 * Tests the animation the unit visual binding selects in an engine-only skirmish game with the standard animation system: a moving unit walks and
 * idles again after its move, a unit under construction constructs, a unit with an enemy target in range attacks, an idle unit idles and a unit
 * type without visual shows nothing.
 */
final class UnitVisualBindingTest {
    private static final int MAP_TILES = 40;
    private static final int TICK_LIMIT = 600;
    private static final int MOVE_DISTANCE = 96;

    private static @NotNull Unit spawnUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, owner, type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static void assertAnimation(@NotNull VisualState state, @NotNull Unit unit, @NotNull AnimationKind kind, int frame) {
        Assertions.assertSame(kind, state.getAnimationKind(unit), () -> "animation of unit " + unit.getIndex());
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
        MotionState motion = game.getSystem(MovementSystem.KEY).getMotionState();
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

        for (int tick = 0; tick < TICK_LIMIT && (motion.getCurrentSpeed(walker) == 0 || orders.getOrderTargetUnit(spearman) != brute); tick++) {
            simulation.tick();
        }

        Assertions.assertSame(brute, orders.getOrderTargetUnit(spearman));
        Assertions.assertEquals(UnitLifecycleState.UNDER_CONSTRUCTION, keep.getLifecycleState());
        assertAnimation(state, walker, AnimationKind.WALK, SkirmishScenario.WALK_FRAME);
        assertAnimation(state, keep, AnimationKind.CONSTRUCT, SkirmishScenario.CONSTRUCT_FRAME);
        assertAnimation(state, spearman, AnimationKind.ATTACK, SkirmishScenario.ATTACK_FRAME);
        assertAnimation(state, idle, AnimationKind.IDLE, SkirmishScenario.IDLE_FRAME);
        Assertions.assertSame(this.scenario.getFigure(), state.getVisualType(idle));
        Assertions.assertNull(state.getVisualType(scout));
        Assertions.assertNull(state.getAnimationKind(scout));
        Assertions.assertFalse(state.isRunning(scout));

        for (int tick = 0; tick < TICK_LIMIT && (motion.getCurrentSpeed(walker) > 0 || orders.getOrderType(walker) == move); tick++) {
            simulation.tick();
        }

        assertAnimation(state, walker, AnimationKind.IDLE, SkirmishScenario.IDLE_FRAME);
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                                      .useSystem(AnimationSystem.KEY, context -> new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding()).build())
                                                      .addTickPhase(AnimationSystem.KEY);
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, this.scenario.getRaiders()))
                .build();

        return Game.create(builder.build(), setup);
    }
}

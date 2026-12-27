package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps a unit after the target of its attack: the pursuit part of the engine default attack behaviors ({@link AttackBehavior},
 * {@link AttackMoveBehavior}). A behavior created with another pursuit closes in on its target by that pursuit's rule.
 * {@snippet :
 * behaviors.register(attack, new AttackBehavior(game.getSystem(CombatSystem.KEY), new TargetPursuit()));
 *}
 * <p>
 * A unit that has the target in range ({@link CombatSystem#isInRange}) stops ({@link MovementSystem#stop}) and becomes immovable
 * ({@link MovementSystem#setImmovable}); otherwise it moves after the target ({@link MovementSystem#setTargetUnit}), which makes it movable
 * again. The pursuit ends for a unit that cannot move (top speed {@code 0}).
 * <p>
 * Determinism contract: the pursuit runs at the point of the tick its behavior runs, draws no random value and allocates nothing.
 */
public class TargetPursuit {
    /**
     * Creates a {@link TargetPursuit} instance.
     */
    public TargetPursuit() {
    }

    /**
     * Keeps a unit after the target of its attack for one tick: it moves towards the target until the target is in range.
     *
     * @param game       the game
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the pursuit goes on, {@code false} if it ended
     */
    public boolean pursue(@NotNull Game game, @NotNull Unit unit, @NotNull Unit targetUnit) {
        MovementSystem movement = game.getSystem(MovementSystem.KEY);

        if (game.getSystem(CombatSystem.KEY).isInRange(unit, targetUnit)) {
            movement.stop(unit);
            movement.setImmovable(unit, true);

            return true;
        }

        if (movement.requireMotionState().getTopSpeed(unit) == 0) {
            return false;
        }

        movement.setTargetUnit(unit, targetUnit);

        return true;
    }
}

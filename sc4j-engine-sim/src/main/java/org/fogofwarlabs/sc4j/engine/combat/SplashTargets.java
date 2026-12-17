package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;

/**
 * Names which units around a hit the splash damage of {@link StandardCombatSystem} reaches ({@link StandardCombatSystem.Builder#setSplashTargets}).
 * The primary target of the hit always takes its share; the attacking unit never does.
 */
public enum SplashTargets {
    /**
     * Only the enemies of the attacker ({@link PlayerRelations#isEnemy}); without an attacker, every unit.
     */
    ENEMIES,
    /**
     * Every unit, the attacker's own and allied units included.
     */
    ALL
}

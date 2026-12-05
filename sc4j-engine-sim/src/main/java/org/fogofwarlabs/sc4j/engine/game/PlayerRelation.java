package org.fogofwarlabs.sc4j.engine.game;

/**
 * Names how one player treats another ({@link PlayerRelations}).
 */
public enum PlayerRelation {
    /**
     * The other player is an ally: its units are not attacked and count as friendly.
     */
    ALLY,
    /**
     * The other player is neither ally nor enemy, such as the owner of the neutral units of a map.
     */
    NEUTRAL,
    /**
     * The other player is an enemy: its units are attacked.
     */
    ENEMY
}

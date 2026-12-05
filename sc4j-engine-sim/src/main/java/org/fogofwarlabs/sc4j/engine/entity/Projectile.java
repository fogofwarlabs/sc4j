package org.fogofwarlabs.sc4j.engine.entity;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the engine fields of a projectile: its position. How it moves and what it carries (weapon, source, target) are columns of the
 * projectile kind that the projectile system declares. A mod whose projectiles need fields of their own extends this class and sets its factory
 * for {@link #KIND} in the game definition.
 */
public class Projectile extends PositionedEntity {
    /**
     * The engine kind of the projectiles in flight.
     */
    public static final @NotNull EntityKind<Projectile> KIND = new EntityKind<>("projectiles", Projectile::new);

    /**
     * Creates a {@link Projectile} instance for one pool slot at {@code (0, 0)}.
     *
     * @param index the entity index in its pool, from the pool's index base up to the base plus the capacity minus one, or {@code 0} for a scratch entity
     */
    public Projectile(int index) {
        super(index);
    }
}

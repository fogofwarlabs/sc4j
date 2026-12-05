package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * Names one kind of entity of a game, such as the units or the projectiles: an open key the owner declares once, as a constant, and registers
 * in the game definition, where the mod sets its pool capacity, its slot policy and, for a subclass of its own, its factory. Every game creates one
 * pool per registered kind. The engine kinds are {@link Unit#KIND} and {@link Projectile#KIND}; a mod declares its own kinds the same way. Kinds
 * compare by identity.
 * <p>
 * The kind's pool capacity ({@link #getPoolCapacityKey()}) is named like the kind and goes up to {@link EntityPool#MAXIMUM_CAPACITY}.
 *
 * @param <E> the entity type
 */
public final class EntityKind<E extends Entity> {
    /**
     * The pattern of a kind name: letters, digits, {@code _}, {@code -} and {@code .}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    private final @NotNull String name;
    private final @NotNull EntityFactory<? extends E> factory;

    private final @NotNull PoolCapacityKey poolCapacityKey;

    /**
     * Creates an {@link EntityKind} instance.
     *
     * @param name    the name in diagnostics and of the kind's pool capacity
     * @param factory creates the entity of each slot unless the game definition sets another factory for the kind
     * @throws IllegalArgumentException if the name is not a valid kind name
     */
    public EntityKind(@NotNull String name, @NotNull EntityFactory<? extends E> factory) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid entity kind name: {0}", name);
        }

        this.name    = name;
        this.factory = factory;

        this.poolCapacityKey = new PoolCapacityKey(name, EntityPool.MAXIMUM_CAPACITY);
    }

    /**
     * @return the name in diagnostics and of the kind's pool capacity
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the factory of the kind's own entity class, used unless the game definition sets another one
     */
    public @NotNull EntityFactory<? extends E> getFactory() {
        return this.factory;
    }

    /**
     * @return the pool capacity of the kind
     */
    public @NotNull PoolCapacityKey getPoolCapacityKey() {
        return this.poolCapacityKey;
    }


    /**
     * @return the kind name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}

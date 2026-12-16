package org.fogofwarlabs.sc4j.engine.entity;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the engine fields of a projectile: its position. Motion, weapon, source and target are columns that the projectile system declares.
 * A mod with fields of its own extends this class and sets its factory for {@link #KIND} in the game definition.
 */
public class Projectile extends PositionedEntity {
    /**
     * The engine kind of the projectiles in flight.
     */
    public static final @NotNull EntityKind<Projectile> KIND = new EntityKind<>("projectiles", Projectile::new);

    /**
     * Creates a {@link Projectile} instance for one pool slot at {@code (0, 0)}.
     *
     * @param index the entity index in its pool, within the pool's index range, or {@code 0} for a scratch entity
     */
    public Projectile(int index) {
        super(index);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is
     * written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only the fields of this entity. A subclass whose {@link #writeSnapshot} reads other state answers for that state too.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }
}

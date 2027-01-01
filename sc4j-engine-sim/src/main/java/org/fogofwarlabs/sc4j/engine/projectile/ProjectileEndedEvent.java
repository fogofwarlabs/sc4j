package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces that a projectile ended, after its hit was dealt and before it leaves the projectile pool: who is credited with it, its target, its
 * last position and whether it hit.
 */
public final class ProjectileEndedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ProjectileEndedEvent> TYPE = EventType.post("projectile.ended", ProjectileEndedEvent.class,
                                                                                       ProjectileEndedEvent::new, ProjectileEndedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull ProjectileEndedEvent source, @NotNull ProjectileEndedEvent target) {
        target.set(source.getProjectile(), source.getCredit(), source.findTargetUnit(), source.getX(), source.getY(), source.isHit());
    }


    private @Nullable Projectile projectile;
    private final @NotNull DamageCredit credit;
    private @Nullable Unit targetUnit;

    private int x;
    private int y;
    private boolean hit;

    /**
     * Creates a {@link ProjectileEndedEvent} instance that is not filled.
     */
    private ProjectileEndedEvent() {
        this.projectile = null;
        this.credit     = new DamageCredit();
        this.targetUnit = null;

        this.x   = 0;
        this.y   = 0;
        this.hit = false;
    }

    /**
     * @return the projectile
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Projectile getProjectile() {
        Projectile filled = this.projectile;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return who is credited with the projectile: the source unit while it lives, the source's owner at the launch and the weapon
     */
    public @NotNull DamageCredit getCredit() {
        return this.credit;
    }

    /**
     * @return the target unit while it is a target, or {@code null} for a projectile launched at a point or whose target is gone
     */
    public @Nullable Unit findTargetUnit() {
        return this.targetUnit;
    }

    /**
     * @return the x coordinate of the projectile's last position
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the y coordinate of the projectile's last position
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return {@code true} if the projectile arrived and hit, {@code false} if it vanished or was removed without hitting
     */
    public boolean isHit() {
        return this.hit;
    }


    /**
     * Fills the event.
     *
     * @param projectile the projectile
     * @param credit     who is credited with the projectile
     * @param targetUnit the target unit, or {@code null} for none
     * @param x          the x coordinate of the projectile's last position
     * @param y          the y coordinate of the projectile's last position
     * @param hit        whether the projectile arrived and hit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Projectile projectile, @NotNull DamageCredit credit, @Nullable Unit targetUnit, int x, int y, boolean hit) {
        this.checkFilling();

        this.projectile = projectile;
        this.credit.set(credit);
        this.targetUnit = targetUnit;

        this.x   = x;
        this.y   = y;
        this.hit = hit;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ProjectileEndedEvent event &&
               event.projectile == this.projectile &&
               event.credit.equals(this.credit) &&
               event.targetUnit == this.targetUnit &&
               event.x == this.x &&
               event.y == this.y &&
               event.hit == this.hit;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.projectile);

        hash = combineHash(hash, this.credit);
        hash = combineHash(hash, this.targetUnit);
        hash = combineHash(hash, this.x);
        hash = combineHash(hash, this.y);
        hash = combineHash(hash, this.hit);

        return hash;
    }
}

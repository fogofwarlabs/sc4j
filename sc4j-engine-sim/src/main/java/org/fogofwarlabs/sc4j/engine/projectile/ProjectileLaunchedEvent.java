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
 * Announces a launched projectile, at its start position: who is credited with it (the source unit, its owner and the weapon) and its target, a
 * unit or a point.
 */
public final class ProjectileLaunchedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ProjectileLaunchedEvent> TYPE = EventType.post("projectile.launched", ProjectileLaunchedEvent.class,
                                                                                          ProjectileLaunchedEvent::new,
                                                                                          ProjectileLaunchedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull ProjectileLaunchedEvent source, @NotNull ProjectileLaunchedEvent target) {
        target.set(source.getProjectile(), source.getCredit(), source.findTargetUnit(), source.getTargetX(), source.getTargetY());
    }


    private @Nullable Projectile projectile;
    private final @NotNull DamageCredit credit;
    private @Nullable Unit targetUnit;

    private int targetX;
    private int targetY;

    /**
     * Creates a {@link ProjectileLaunchedEvent} instance that is not filled.
     */
    private ProjectileLaunchedEvent() {
        this.projectile = null;
        this.credit     = new DamageCredit();
        this.targetUnit = null;

        this.targetX = 0;
        this.targetY = 0;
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
     * @return who is credited with the projectile: the source unit, its owner and the weapon
     */
    public @NotNull DamageCredit getCredit() {
        return this.credit;
    }

    /**
     * @return the target unit, or {@code null} for a projectile launched at a point
     */
    public @Nullable Unit findTargetUnit() {
        return this.targetUnit;
    }

    /**
     * @return the x coordinate of the target point, the target unit's position for a projectile launched at a unit
     */
    public int getTargetX() {
        return this.targetX;
    }

    /**
     * @return the y coordinate of the target point, the target unit's position for a projectile launched at a unit
     */
    public int getTargetY() {
        return this.targetY;
    }


    /**
     * Fills the event.
     *
     * @param projectile the projectile
     * @param credit     who is credited with the projectile
     * @param targetUnit the target unit, or {@code null} for a point
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Projectile projectile, @NotNull DamageCredit credit, @Nullable Unit targetUnit, int targetX, int targetY) {
        this.checkFilling();

        this.projectile = projectile;
        this.credit.set(credit);
        this.targetUnit = targetUnit;

        this.targetX = targetX;
        this.targetY = targetY;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ProjectileLaunchedEvent event &&
               event.projectile == this.projectile &&
               event.credit.equals(this.credit) &&
               event.targetUnit == this.targetUnit &&
               event.targetX == this.targetX &&
               event.targetY == this.targetY;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.projectile);

        hash = combineHash(hash, this.credit);
        hash = combineHash(hash, this.targetUnit);
        hash = combineHash(hash, this.targetX);
        hash = combineHash(hash, this.targetY);

        return hash;
    }
}

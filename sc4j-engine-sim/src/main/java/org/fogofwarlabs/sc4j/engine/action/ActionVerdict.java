package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.ability.AbilitySystem;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Says whether an action of a player may happen now, and why not, for an order, a training, a research, a construction, a cancel, a rally
 * point, a load or an ability. {@link PlayerActions} returns the verdict of what it did or checked. A refused action changes nothing.
 * <p>
 * Verdicts are immutable and compare by identity; {@link #hasSameValues} compares their values. The verdicts without detail are shared
 * constants; a verdict that names a resource or capacity kind or a requirement result is created by its factory. A game creates the site
 * refusals of its own rules once ({@link #ofSiteRefusal}) and keeps each as a constant.
 * {@snippet :
 * public static final ActionVerdict TOO_CLOSE = ActionVerdict.ofSiteRefusal("my-mod:too-close-to-resources");
 *}
 */
public final class ActionVerdict {
    /**
     * The verdict of an allowed action.
     */
    public static final @NotNull ActionVerdict ALLOWED = new ActionVerdict(Reason.ALLOWED, null, null, null, null);
    /**
     * The verdict of an action with a unit the player does not own.
     */
    public static final @NotNull ActionVerdict NOT_OWNED = new ActionVerdict(Reason.NOT_OWNED, null, null, null, null);
    /**
     * The verdict of an action with a unit that is not complete.
     */
    public static final @NotNull ActionVerdict NOT_COMPLETE = new ActionVerdict(Reason.NOT_COMPLETE, null, null, null, null);
    /**
     * The verdict of an action the game or the unit cannot do at all.
     */
    public static final @NotNull ActionVerdict UNSUPPORTED = new ActionVerdict(Reason.UNSUPPORTED, null, null, null, null);
    /**
     * The verdict of an action whose queue is full.
     */
    public static final @NotNull ActionVerdict QUEUE_FULL = new ActionVerdict(Reason.QUEUE_FULL, null, null, null, null);
    /**
     * The verdict of an action the acting unit already does, a research another unit of the player already does, or an order that would
     * interrupt one that cannot be interrupted.
     */
    public static final @NotNull ActionVerdict BUSY = new ActionVerdict(Reason.BUSY, null, null, null, null);
    /**
     * The verdict of an action whose target is not valid.
     */
    public static final @NotNull ActionVerdict INVALID_TARGET = new ActionVerdict(Reason.INVALID_TARGET, null, null, null, null);
    /**
     * The verdict of a queued order whose type cannot be queued.
     */
    public static final @NotNull ActionVerdict NOT_QUEUEABLE = new ActionVerdict(Reason.NOT_QUEUEABLE, null, null, null, null);
    /**
     * The verdict of an ability whose unit has less energy than the ability costs.
     */
    public static final @NotNull ActionVerdict NOT_ENOUGH_ENERGY = new ActionVerdict(Reason.NOT_ENOUGH_ENERGY, null, null, null, null);
    /**
     * The verdict of an ability whose unit used it and may not use it again yet.
     */
    public static final @NotNull ActionVerdict COOLING_DOWN = new ActionVerdict(Reason.COOLING_DOWN, null, null, null, null);
    /**
     * The verdict of a load into a container that has no room for the unit.
     */
    public static final @NotNull ActionVerdict NO_ROOM = new ActionVerdict(Reason.NO_ROOM, null, null, null, null);
    /**
     * The verdict of a site whose terrain does not take buildings.
     */
    public static final @NotNull ActionVerdict NOT_BUILDABLE = new ActionVerdict(Reason.INVALID_SITE, null, null, null, "not-buildable");
    /**
     * The verdict of a site a unit that cannot be pushed aside stands on.
     */
    public static final @NotNull ActionVerdict BLOCKED = new ActionVerdict(Reason.INVALID_SITE, null, null, null, "blocked");

    /**
     * Names why an action is allowed or refused.
     */
    public enum Reason {
        /**
         * The action is allowed.
         */
        ALLOWED,
        /**
         * The acting unit does not belong to the player, or has no owner.
         */
        NOT_OWNED,
        /**
         * The acting unit is not complete: it is still under construction, or not yet completed after its spawn.
         */
        NOT_COMPLETE,
        /**
         * The game or the acting unit cannot do the action at all, for example a game without the system of the action.
         */
        UNSUPPORTED,
        /**
         * A requirement of the action is not met ({@link #findRequirement()}).
         */
        MISSING_REQUIREMENT,
        /**
         * The player lacks a resource of the action's cost ({@link #findResourceKind()}).
         */
        MISSING_RESOURCE,
        /**
         * The player lacks a capacity the action's unit uses ({@link #findCapacityKind()}).
         */
        MISSING_CAPACITY,
        /**
         * The queue of the acting unit is full.
         */
        QUEUE_FULL,
        /**
         * The acting unit is busy: it already does what the action starts, for example a research, another unit of the player already researches
         * what the action starts, or its current order cannot be interrupted.
         */
        BUSY,
        /**
         * The target of the action is not valid: a type the action cannot make, an empty queue slot, nothing to cancel, an order target without
         * what the order needs.
         */
        INVALID_TARGET,
        /**
         * The action would queue an order whose type cannot be queued.
         */
        NOT_QUEUEABLE,
        /**
         * The container of a load has no room for the unit: its free space or its passenger slots are used up.
         */
        NO_ROOM,
        /**
         * The site of a building does not take it: an engine refusal ({@link #NOT_BUILDABLE}, {@link #BLOCKED}) or one the game defines
         * ({@link #ofSiteRefusal}).
         */
        INVALID_SITE,
        /**
         * The acting unit has less energy than the ability costs ({@link AbilitySystem}).
         */
        NOT_ENOUGH_ENERGY,
        /**
         * The acting unit used the ability and may not use it again yet ({@link AbilitySystem#getCooldown}).
         */
        COOLING_DOWN
    }

    /**
     * Creates an {@link ActionVerdict} instance of a requirement that is not met.
     *
     * @param requirement the result of the requirement check
     * @return the created {@link ActionVerdict} instance
     * @throws IllegalArgumentException if the requirement is met
     */
    public static @NotNull ActionVerdict ofRequirement(@NotNull RequirementResult requirement) {
        if (requirement.isMet()) {
            throw Exceptions.newIllegalArgumentException("The requirement {0} is met.", requirement);
        }

        return new ActionVerdict(Reason.MISSING_REQUIREMENT, requirement, null, null, null);
    }

    /**
     * Creates an {@link ActionVerdict} instance of a resource the player lacks.
     *
     * @param resourceKind the resource kind
     * @return the created {@link ActionVerdict} instance
     */
    public static @NotNull ActionVerdict ofMissingResource(@NotNull ResourceKind resourceKind) {
        return new ActionVerdict(Reason.MISSING_RESOURCE, null, resourceKind, null, null);
    }

    /**
     * Creates an {@link ActionVerdict} instance of a capacity the player lacks.
     *
     * @param capacityKind the capacity kind
     * @return the created {@link ActionVerdict} instance
     */
    public static @NotNull ActionVerdict ofMissingCapacity(@NotNull CapacityKind capacityKind) {
        return new ActionVerdict(Reason.MISSING_CAPACITY, null, null, capacityKind, null);
    }

    /**
     * Creates an {@link ActionVerdict} instance of a site refusal of the game's own rules. The game keeps it as a constant; verdicts compare by
     * identity.
     *
     * @param name the name of the refusal, for diagnostics and for the game's own texts
     * @return the created {@link ActionVerdict} instance
     */
    public static @NotNull ActionVerdict ofSiteRefusal(@NotNull String name) {
        return new ActionVerdict(Reason.INVALID_SITE, null, null, null, name);
    }

    private final @NotNull Reason reason;

    private final @Nullable RequirementResult requirement;
    private final @Nullable ResourceKind resourceKind;
    private final @Nullable CapacityKind capacityKind;
    private final @Nullable String siteRefusal;

    private ActionVerdict(@NotNull Reason reason,
                          @Nullable RequirementResult requirement,
                          @Nullable ResourceKind resourceKind, @Nullable CapacityKind capacityKind,
                          @Nullable String siteRefusal) {
        this.reason = reason;

        this.requirement  = requirement;
        this.resourceKind = resourceKind;
        this.capacityKind = capacityKind;
        this.siteRefusal  = siteRefusal;
    }

    /**
     * @return why the action is allowed or refused
     */
    public @NotNull Reason getReason() {
        return this.reason;
    }

    /**
     * @return {@code true} if the action is allowed, {@code false} if it is refused
     */
    public boolean isAllowed() {
        return this.reason == Reason.ALLOWED;
    }

    /**
     * Checks whether the action is allowed or refused only for now. A verdict is not attainable if the actor is not owned, the action is
     * unsupported, its target is invalid or a requirement can never be met ({@link RequirementResult#isAttainable}).
     *
     * @return {@code true} if the action is allowed or may be allowed later, {@code false} if the actor can never do it
     */
    public boolean isAttainable() {
        RequirementResult missing = this.requirement;

        return switch (this.reason) {
            case NOT_OWNED, UNSUPPORTED, INVALID_TARGET -> false;
            case MISSING_REQUIREMENT -> missing != null && missing.isAttainable();
            default -> true;
        };
    }

    /**
     * @return the result of the requirement that is not met, or {@code null} if the verdict is not about a requirement
     */
    public @Nullable RequirementResult findRequirement() {
        return this.requirement;
    }

    /**
     * @return the resource kind the player lacks, or {@code null} if the verdict is not about a resource
     */
    public @Nullable ResourceKind findResourceKind() {
        return this.resourceKind;
    }

    /**
     * @return the capacity kind the player lacks, or {@code null} if the verdict is not about a capacity
     */
    public @Nullable CapacityKind findCapacityKind() {
        return this.capacityKind;
    }

    /**
     * @return the name of a refused site's refusal, or {@code null} if the verdict is not about a site
     */
    public @Nullable String findSiteRefusalName() {
        return this.siteRefusal;
    }

    /**
     * Tests whether another verdict has the same reason, requirement result, missing resource or capacity kind and site refusal name.
     *
     * @param other the other verdict, or {@code null}
     * @return {@code true} if both verdicts have the same values, {@code false} otherwise or for {@code null}
     */
    public boolean hasSameValues(@Nullable ActionVerdict other) {
        return other == this ||
               other != null &&
               other.reason == this.reason &&
               Objects.equals(other.requirement, this.requirement) &&
               other.resourceKind == this.resourceKind &&
               other.capacityKind == this.capacityKind &&
               Objects.equals(other.siteRefusal, this.siteRefusal);
    }


    /**
     * @return the reason and its detail, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        for (Object detail : new Object[]{this.requirement, this.resourceKind, this.capacityKind, this.siteRefusal}) {
            if (detail != null) {
                return this.reason + " (" + detail + ")";
            }
        }

        return this.reason.name();
    }
}

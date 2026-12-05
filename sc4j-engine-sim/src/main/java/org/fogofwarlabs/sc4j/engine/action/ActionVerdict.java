package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Says whether an action of a player may happen now, and why not: the one answer the systems give for an order, a training, a research, a
 * construction, a cancel or a rally point. The systems check their rules once and return a verdict; the commands and the computer players act
 * through {@link PlayerActions}, which returns the verdict of what it did, and the client shows the verdict of a check as the reason a button is
 * disabled. A refused action changes nothing.
 * <p>
 * Verdicts are immutable. The verdicts without detail are shared constants; a verdict that names a resource or capacity kind, a requirement result
 * or a site is created by its factory, and the systems keep the verdicts they return, so a check allocates nothing.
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
     * The verdicts of the refused sites, one per placement verdict in the order of their first refusal; reads and writes hold its lock.
     */
    private static final @NotNull List<@NotNull ActionVerdict> SITE_VERDICTS = new ArrayList<>();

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
         * A requirement of the action is not met ({@link #getRequirement()}).
         */
        MISSING_REQUIREMENT,
        /**
         * The player lacks a resource of the action's cost ({@link #getResourceKind()}).
         */
        MISSING_RESOURCE,
        /**
         * The player lacks a capacity the action's unit uses ({@link #getCapacityKind()}).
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
         * The site of a building does not take it ({@link #getPlacement()}): an engine refusal or one the game defines.
         */
        INVALID_SITE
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
     * Returns the verdict of a site: {@link #ALLOWED} for a site that takes the building, else the shared verdict of the refused site, also of a
     * refusal the game defines ({@link PlacementVerdict#ofRefusal}).
     * <p>
     * The first refusal of a placement verdict creates its verdict; later ones find it by identity among the few refusals there are, so that a
     * game keeps each refusal as a constant.
     *
     * @param placement the verdict of the placement rules for the site
     * @return the shared verdict of the site
     */
    public static @NotNull ActionVerdict ofSite(@NotNull PlacementVerdict placement) {
        if (placement.isPlaceable()) {
            return ALLOWED;
        }

        synchronized (SITE_VERDICTS) {
            for (int index = 0; index < SITE_VERDICTS.size(); index++) {
                ActionVerdict verdict = SITE_VERDICTS.get(index);

                if (verdict.placement == placement) {
                    return verdict;
                }
            }

            ActionVerdict created = new ActionVerdict(Reason.INVALID_SITE, null, null, null, placement);

            SITE_VERDICTS.add(created);

            return created;
        }
    }

    private final @NotNull Reason reason;

    private final @Nullable RequirementResult requirement;
    private final @Nullable ResourceKind resourceKind;
    private final @Nullable CapacityKind capacityKind;
    private final @Nullable PlacementVerdict placement;

    private ActionVerdict(@NotNull Reason reason,
                          @Nullable RequirementResult requirement,
                          @Nullable ResourceKind resourceKind, @Nullable CapacityKind capacityKind,
                          @Nullable PlacementVerdict placement) {
        this.reason = reason;

        this.requirement  = requirement;
        this.resourceKind = resourceKind;
        this.capacityKind = capacityKind;
        this.placement    = placement;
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
     * Returns whether the action is allowed or refused only for now: a requirement the player may still meet
     * ({@link RequirementResult#isAttainable}), a missing resource or capacity, a full queue, a busy or incomplete actor, a site that does not take
     * the building. A client offers the action of an attainable verdict and shows it refused until it is allowed. The actor can never do the
     * action when it is not owned, the action is unsupported, its target is invalid or a requirement is never met for the actor.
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
    public @Nullable RequirementResult getRequirement() {
        return this.requirement;
    }

    /**
     * @return the resource kind the player lacks, or {@code null} if the verdict is not about a resource
     */
    public @Nullable ResourceKind getResourceKind() {
        return this.resourceKind;
    }

    /**
     * @return the capacity kind the player lacks, or {@code null} if the verdict is not about a capacity
     */
    public @Nullable CapacityKind getCapacityKind() {
        return this.capacityKind;
    }

    /**
     * @return the verdict of the placement rules for a refused site, or {@code null} if the verdict is not about a site
     */
    public @Nullable PlacementVerdict getPlacement() {
        return this.placement;
    }


    /**
     * @return the reason and its detail, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        for (Object detail : new Object[]{this.requirement, this.resourceKind, this.capacityKind, this.placement}) {
            if (detail != null) {
                return this.reason + " (" + detail + ")";
            }
        }

        return this.reason.name();
    }
}

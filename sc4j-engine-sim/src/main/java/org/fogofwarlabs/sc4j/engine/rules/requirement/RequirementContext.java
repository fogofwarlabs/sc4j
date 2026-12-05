package org.fogofwarlabs.sc4j.engine.rules.requirement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names one requirement check for its conditions: the action, the type and its index in the content, the player, the acting unit and the game
 * content. A requirement system keeps one context and sets it for every check ({@link #set}), so a check allocates nothing.
 */
public final class RequirementContext {
    private static <V> @NotNull V requireSet(@Nullable V value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The requirement context is not set.");
        }

        return value;
    }

    private final @NotNull GameContent content;

    private @Nullable RequirementAction<?> action;
    private @Nullable ContentType type;
    private int typeIndex;
    private @Nullable Player player;
    private @Nullable Unit actor;

    /**
     * Creates a {@link RequirementContext} instance over the content of a game; it is set before use ({@link #set}).
     *
     * @param content the content of the game
     */
    public RequirementContext(@NotNull GameContent content) {
        this.content = content;

        this.action    = null;
        this.type      = null;
        this.typeIndex = 0;
        this.player    = null;
        this.actor     = null;
    }

    /**
     * @return the content of the game
     */
    public @NotNull GameContent getContent() {
        return this.content;
    }

    /**
     * @return the action
     * @throws IllegalStateException if the context is not set
     */
    public @NotNull RequirementAction<?> getAction() {
        return requireSet(this.action);
    }

    /**
     * @return the type the action is checked for, of the action's subject kind
     * @throws IllegalStateException if the context is not set
     */
    public @NotNull ContentType getType() {
        return requireSet(this.type);
    }

    /**
     * @return the index of the type in the content, its row in the tables of its kind
     */
    public int getTypeIndex() {
        return this.typeIndex;
    }

    /**
     * @return the player
     * @throws IllegalStateException if the context is not set
     */
    public @NotNull Player getPlayer() {
        return requireSet(this.player);
    }

    /**
     * @return the acting unit, or {@code null} without one
     */
    public @Nullable Unit getActor() {
        return this.actor;
    }

    /**
     * @return the type of the acting unit, or {@code null} without an acting unit or type
     */
    public @Nullable UnitType getActorType() {
        Unit unit = this.actor;

        return unit != null ? unit.getType() : null;
    }


    /**
     * Sets the context.
     *
     * @param action    the action
     * @param type      the type, of the action's subject kind
     * @param typeIndex the index of the type in the content
     * @param player    the player
     * @param actor     the acting unit, or {@code null} without one
     * @return this instance for chaining
     */
    public @NotNull RequirementContext set(@NotNull RequirementAction<?> action, @NotNull ContentType type, int typeIndex,
                                           @NotNull Player player, @Nullable Unit actor) {
        this.action    = action;
        this.type      = type;
        this.typeIndex = typeIndex;
        this.player    = player;
        this.actor     = actor;

        return this;
    }
}

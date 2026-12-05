package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names what a stat value is computed for: the game (its content with the player tables, and every other part of its state a modifier reads,
 * such as a system's per-unit state), the player, the subject of the stat (a unit type for a unit stat, a weapon type for a weapon stat), the unit
 * type the value is for and the unit, if there is one. A system keeps one query per subject kind and sets it before every computation
 * ({@link #set}), so a computation allocates nothing.
 * <p>
 * A query may name no subject ({@link #findSubject()}): a stat of a subject kind asked for a unit type alone, such as a weapon factor of a unit
 * type whatever weapon it fires. A modifier that applies to every subject applies to it; one that selects subjects does not.
 *
 * @param <S> the subject identity type
 */
public final class StatQuery<S extends ContentType> {
    private final @NotNull Game game;

    private @Nullable Player player;
    private @Nullable S subject;
    private @Nullable UnitType unitType;
    private @Nullable Unit unit;

    /**
     * Creates a {@link StatQuery} instance over a game; it is set before use ({@link #set}).
     *
     * @param game the game
     */
    public StatQuery(@NotNull Game game) {
        this.game = game;

        this.player   = null;
        this.subject  = null;
        this.unitType = null;
        this.unit     = null;
    }

    /**
     * @return the game the value is computed in
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the content of the game: its type tables and player tables
     */
    public @NotNull GameContent getContent() {
        return this.game.getContent();
    }

    /**
     * @return the player the value is for
     * @throws IllegalStateException if the query is not set
     */
    public @NotNull Player getPlayer() {
        Player value = this.player;

        if (value == null) {
            throw Exceptions.newIllegalStateException("The stat query is not set.");
        }

        return value;
    }

    /**
     * @return the subject of the stat
     * @throws IllegalStateException if the query is not set or names no subject
     */
    public @NotNull S getSubject() {
        S value = this.subject;

        if (value == null) {
            throw Exceptions.newIllegalStateException("The stat query names no subject.");
        }

        return value;
    }

    /**
     * @return the subject of the stat, or {@code null} for a stat asked without subject, such as a weapon factor of a unit type
     */
    public @Nullable S findSubject() {
        return this.subject;
    }

    /**
     * @return the unit type the value is for: a unit stat's subject, the weapon holder's type of a weapon stat, or {@code null} without one
     */
    public @Nullable UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return the unit the value is for, or {@code null} for a value of a type without a unit
     */
    public @Nullable Unit getUnit() {
        return this.unit;
    }


    /**
     * Sets the query.
     *
     * @param player   the player the value is for
     * @param subject  the subject of the stat, or {@code null} for a stat asked without subject
     * @param unitType the unit type the value is for, or {@code null} without one
     * @param unit     the unit the value is for, or {@code null} without one
     * @return this instance for chaining
     */
    public @NotNull StatQuery<S> set(@NotNull Player player, @Nullable S subject, @Nullable UnitType unitType, @Nullable Unit unit) {
        this.player   = player;
        this.subject  = subject;
        this.unitType = unitType;
        this.unit     = unit;

        return this;
    }
}

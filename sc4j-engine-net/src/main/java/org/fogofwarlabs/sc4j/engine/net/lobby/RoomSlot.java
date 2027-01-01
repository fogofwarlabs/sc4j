package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Describes one player slot of a room, the draft of a {@link PlayerSlot}: its index, what holds it ({@link SlotState}: open, closed, a member
 * of the room, a computer player), the member that plays it, its team, its colour, its faction ({@code null} for one the rules choose at the
 * start) and the game's own values of the slot ({@link GameOptions}, for example a computer player's level). A slot is immutable; a change
 * makes a new slot.
 */
public final class RoomSlot {
    /**
     * The largest slot index, team number and colour index, which the room message encodes in two bytes.
     */
    public static final int MAXIMUM_VALUE = 0xFFFE;

    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link RoomSlot} instance of an open slot without faction.
     *
     * @param index      the slot index, the index of the slot's player in the game
     * @param team       the team, {@link Team#NONE} for none; slots of one team are allies
     * @param colorIndex the index of the player colour
     * @return the created {@link RoomSlot} instance
     * @throws IllegalArgumentException if an index is negative, or an index or the team number is above {@value #MAXIMUM_VALUE}
     */
    public static @NotNull RoomSlot open(int index, @NotNull Team team, int colorIndex) {
        return new RoomSlot(index, SlotState.OPEN, null, team, colorIndex, null);
    }


    private final int index;

    private final @NotNull SlotState state;
    private final @Nullable LockstepPeer member;

    private final @NotNull Team team;
    private final int colorIndex;
    private final @Nullable Faction faction;

    private final @NotNull GameOptions options;

    /**
     * Creates a {@link RoomSlot} instance without slot options.
     *
     * @param index      the slot index, the index of the slot's player in the game
     * @param state      what holds the slot
     * @param member     the member that plays a {@link SlotState#HUMAN} slot, {@code null} for any other state
     * @param team       the team, {@link Team#NONE} for none; slots of one team are allies
     * @param colorIndex the index of the player colour
     * @param faction    the faction, or {@code null} for one the rules choose at the start
     * @throws IllegalArgumentException if an index is negative, an index or the team number is above {@value #MAXIMUM_VALUE}, or the member does not fit the state
     */
    public RoomSlot(int index, @NotNull SlotState state, @Nullable LockstepPeer member,
                    @NotNull Team team, int colorIndex, @Nullable Faction faction) {
        this(index, state, member, team, colorIndex, faction, GameOptions.DEFAULTS);
    }

    /**
     * Creates a {@link RoomSlot} instance.
     *
     * @param index      the slot index, the index of the slot's player in the game
     * @param state      what holds the slot
     * @param member     the member that plays a {@link SlotState#HUMAN} slot, {@code null} for any other state
     * @param team       the team, {@link Team#NONE} for none; slots of one team are allies
     * @param colorIndex the index of the player colour
     * @param faction    the faction, or {@code null} for one the rules choose at the start
     * @param options    the game's own values of the slot, which the setup codec writes
     * @throws IllegalArgumentException if an index is negative, an index or the team number is above {@value #MAXIMUM_VALUE}, or the member does not fit the state
     */
    public RoomSlot(int index, @NotNull SlotState state, @Nullable LockstepPeer member,
                    @NotNull Team team, int colorIndex, @Nullable Faction faction,
                    @NotNull GameOptions options) {
        if (index < 0 || index > MAXIMUM_VALUE || team.getNumber() > MAXIMUM_VALUE || colorIndex < 0 || colorIndex > MAXIMUM_VALUE) {
            throw Exceptions.newIllegalArgumentException("Invalid room slot: slot {0}, team {1}, color {2}", index, team, colorIndex);
        }

        if ((member != null) != (state == SlotState.HUMAN)) {
            throw Exceptions.newIllegalArgumentException("The slot {0} is {1} with the member {2}.", index, state, member);
        }

        this.index = index;

        this.state  = state;
        this.member = member;

        this.team       = team;
        this.colorIndex = colorIndex;
        this.faction    = faction;

        this.options = options;
    }

    /**
     * @return the slot index, the index of the slot's player in the game
     */
    public int getIndex() {
        return this.index;
    }

    /**
     * @return what holds the slot
     */
    public @NotNull SlotState getState() {
        return this.state;
    }

    /**
     * @return the member that plays the slot, or {@code null} unless the slot is {@link SlotState#HUMAN}
     */
    public @Nullable LockstepPeer findMember() {
        return this.member;
    }

    /**
     * @return the team, {@link Team#NONE} for none; slots of one team are allies
     */
    public @NotNull Team getTeam() {
        return this.team;
    }

    /**
     * @return the index of the player colour
     */
    public int getColorIndex() {
        return this.colorIndex;
    }

    /**
     * @return the faction, or {@code null} for one the rules choose at the start
     */
    public @Nullable Faction findFaction() {
        return this.faction;
    }

    /**
     * @return the game's own values of the slot, {@link GameOptions#DEFAULTS} unless set
     */
    public @NotNull GameOptions getOptions() {
        return this.options;
    }

    /**
     * Returns the value of a slot option.
     *
     * @param <T>    the value type
     * @param option the option
     * @return the value the slot sets, or the option default
     * @throws IllegalStateException if the option is required and the slot does not set it
     */
    public <T> @NotNull T getOption(@NotNull GameOption<T> option) {
        return this.options.get(option);
    }

    /**
     * @return {@code true} if a player plays the slot in the game (a member or a computer player), {@code false} otherwise
     */
    public boolean isPlayed() {
        return this.state == SlotState.HUMAN || this.state == SlotState.COMPUTER;
    }


    /**
     * Returns this slot held by a member.
     *
     * @param holder the member
     * @return a copy of this slot, {@link SlotState#HUMAN} with the member
     */
    public @NotNull RoomSlot withMember(@NotNull LockstepPeer holder) {
        return new RoomSlot(this.index, SlotState.HUMAN, holder, this.team, this.colorIndex, this.faction, this.options);
    }

    /**
     * Returns this slot in another state without member.
     *
     * @param changed the state, not {@link SlotState#HUMAN}
     * @return a copy of this slot in the state
     * @throws IllegalArgumentException if the state is {@link SlotState#HUMAN}
     */
    public @NotNull RoomSlot withState(@NotNull SlotState changed) {
        return new RoomSlot(this.index, changed, null, this.team, this.colorIndex, this.faction, this.options);
    }

    /**
     * Returns this slot with another team.
     *
     * @param changed the team, {@link Team#NONE} for none
     * @return a copy of this slot with the team
     * @throws IllegalArgumentException if the team number is above {@value #MAXIMUM_VALUE}
     */
    public @NotNull RoomSlot withTeam(@NotNull Team changed) {
        return new RoomSlot(this.index, this.state, this.member, changed, this.colorIndex, this.faction, this.options);
    }

    /**
     * Returns this slot with another colour.
     *
     * @param changed the index of the player colour
     * @return a copy of this slot with the colour
     * @throws IllegalArgumentException if the index is negative or above {@value #MAXIMUM_VALUE}
     */
    public @NotNull RoomSlot withColorIndex(int changed) {
        return new RoomSlot(this.index, this.state, this.member, this.team, changed, this.faction, this.options);
    }

    /**
     * Returns this slot with another faction.
     *
     * @param changed the faction, or {@code null} for one the rules choose at the start
     * @return a copy of this slot with the faction
     */
    public @NotNull RoomSlot withFaction(@Nullable Faction changed) {
        return new RoomSlot(this.index, this.state, this.member, this.team, this.colorIndex, changed, this.options);
    }

    /**
     * Returns this slot with other slot options.
     *
     * @param changed the game's own values of the slot
     * @return a copy of this slot with the options
     */
    public @NotNull RoomSlot withOptions(@NotNull GameOptions changed) {
        return new RoomSlot(this.index, this.state, this.member, this.team, this.colorIndex, this.faction, changed);
    }

    /**
     * Creates the player slot of the game setup.
     *
     * @param defaultFaction the faction of a slot without one, or {@code null}
     * @return the created {@link PlayerSlot} instance: {@link ControllerKind#HUMAN} for a member, {@link ControllerKind#COMPUTER} otherwise
     */
    public @NotNull PlayerSlot createPlayerSlot(@Nullable Faction defaultFaction) {
        return this.createPlayerSlot(defaultFaction, ControllerKind.HUMAN);
    }

    /**
     * Creates the player slot of the game setup with the controller kind of a member's slot, for example {@link ControllerKind#COMPUTER} for
     * computer players every machine runs in a headless game.
     *
     * @param defaultFaction the faction of a slot without one, or {@code null}
     * @param memberKind     the controller kind of a slot a member plays
     * @return the created {@link PlayerSlot} instance: the member kind for a member, {@link ControllerKind#COMPUTER} otherwise
     */
    public @NotNull PlayerSlot createPlayerSlot(@Nullable Faction defaultFaction, @NotNull ControllerKind memberKind) {
        return new PlayerSlot(this.index, this.state == SlotState.HUMAN ? memberKind : ControllerKind.COMPUTER, this.team, this.colorIndex,
                              this.faction != null ? this.faction : defaultFaction);
    }

    /**
     * Compares two slots.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link RoomSlot} with the same values, member and options, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof RoomSlot slot && this.index == slot.index && this.state == slot.state && this.member == slot.member &&
               this.team.equals(slot.team) && this.colorIndex == slot.colorIndex && this.faction == slot.faction &&
               RoomState.isSameOptions(this.options, slot.options);
    }

    /**
     * @return the hash code of the values without the options
     */
    @Override
    public int hashCode() {
        int hash = this.index;

        hash = HASH_MULTIPLIER * hash + this.state.ordinal();
        hash = HASH_MULTIPLIER * hash + Objects.hashCode(this.member);
        hash = HASH_MULTIPLIER * hash + this.team.hashCode();
        hash = HASH_MULTIPLIER * hash + this.colorIndex;

        return HASH_MULTIPLIER * hash + Objects.hashCode(this.faction);
    }

    /**
     * @return the values, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "RoomSlot[" + this.index + ", " + this.state + (this.member == null ? "" : " " + this.member) + ", team " + this.team + ", color " +
               this.colorIndex + ", faction " + this.faction + ", options " + this.options.getCount() + "]";
    }
}

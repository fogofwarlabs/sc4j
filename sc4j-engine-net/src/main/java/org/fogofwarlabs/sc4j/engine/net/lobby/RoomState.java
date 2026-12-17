package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Holds a room as its host announced it, the same on the host and on every guest: the draft of the game setup. It has the map, the player
 * slots in ascending index order ({@link RoomSlot}), the members in the order they joined, the host first ({@link RoomMember}; a member
 * without slot observes), the most members the room takes, the game options ({@link GameOptions}) and the rules of the game's session
 * ({@link SessionRules}). The host changes the room by {@link RoomChange}s its {@link RoomRules} allow, and builds the game setup from it at
 * the start ({@link RoomRules#createSetup}). A room is immutable; a change makes a new room.
 */
public final class RoomState {
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link RoomState} instance without members.
     *
     * @param map      the room's map
     * @param slots    the player slots in ascending index order, none held by a member; copied
     * @param capacity the members the room takes at most, the host included, {@code 1} to {@value RoomDescription#MAXIMUM_MEMBERS}
     * @param options  the game options
     * @param rules    the rules of the game's session
     * @return the created {@link RoomState} instance
     * @throws IllegalArgumentException if the slots are not in ascending index order, a slot is held by a member or the capacity is out of range
     */
    public static @NotNull RoomState create(@NotNull MapReference map, @NotNull List<@NotNull RoomSlot> slots, int capacity,
                                            @NotNull GameOptions options, @NotNull SessionRules rules) {
        return new RoomState(map, slots, List.of(), capacity, options, rules);
    }

    /**
     * Compares the values of two session rules.
     */
    private static boolean isSameRules(@NotNull SessionRules first, @NotNull SessionRules second) {
        TurnSchedule firstSchedule = first.getTurnSchedule();
        TurnSchedule secondSchedule = second.getTurnSchedule();

        if (firstSchedule != null || secondSchedule != null) {
            return firstSchedule != null && secondSchedule != null && firstSchedule.getTicksPerTurn() == secondSchedule.getTicksPerTurn() &&
                   firstSchedule.getLatencyTurns() == secondSchedule.getLatencyTurns();
        }

        return first.getMaximumDelay() == second.getMaximumDelay() && first.getAllowedModes().equals(second.getAllowedModes()) &&
               first.getMaximumRollbackTicks() == second.getMaximumRollbackTicks() && first.getHashInterval() == second.getHashInterval();
    }

    /**
     * Compares the values of two option sets.
     */
    private static boolean isSameOptions(@NotNull GameOptions first, @NotNull GameOptions second) {
        if (first.getCount() != second.getCount()) {
            return false;
        }

        for (int index = 0; index < first.getCount(); index++) {
            if (first.getOption(index) != second.getOption(index) ||
                !first.get(first.getOption(index)).equals(second.get(second.getOption(index)))) {
                return false;
            }
        }

        return true;
    }

    private static @Nullable RoomMember findMember(@NotNull List<@NotNull RoomMember> members, @NotNull LockstepPeer peer) {
        for (RoomMember member : members) {
            if (member.getPeer() == peer) {
                return member;
            }
        }

        return null;
    }

    private static @Nullable RoomSlot findSlot(@NotNull List<@NotNull RoomSlot> slots, @NotNull LockstepPeer peer) {
        for (RoomSlot slot : slots) {
            if (slot.getMember() == peer) {
                return slot;
            }
        }

        return null;
    }


    private final @NotNull MapReference map;
    private final @NotNull List<@NotNull RoomSlot> slots;

    private final @NotNull List<@NotNull RoomMember> members;
    private final int capacity;

    private final @NotNull GameOptions options;
    private final @NotNull SessionRules rules;

    /**
     * Creates a {@link RoomState} instance.
     * <p>
     * The slots must be in ascending index order, a held slot must be held by a member of the room that holds no other slot, no two members
     * may be one participant, and the members may not be more than the capacity.
     *
     * @param map      the room's map
     * @param slots    the player slots in ascending index order; copied
     * @param members  the members in the order they joined, the host first; copied
     * @param capacity the members the room takes at most, the host included, {@code 1} to {@value RoomDescription#MAXIMUM_MEMBERS}
     * @param options  the game options
     * @param rules    the rules of the game's session
     * @throws IllegalArgumentException if the slots, the members or the capacity do not meet these conditions
     */
    public RoomState(@NotNull MapReference map, @NotNull List<@NotNull RoomSlot> slots, @NotNull List<@NotNull RoomMember> members, int capacity,
                     @NotNull GameOptions options, @NotNull SessionRules rules) {
        if (capacity < 1 || capacity > RoomDescription.MAXIMUM_MEMBERS || members.size() > capacity) {
            throw Exceptions.newIllegalArgumentException("The room has {0} members and takes {1}.", members.size(), capacity);
        }

        for (int index = 0; index < slots.size(); index++) {
            RoomSlot slot = slots.get(index);
            LockstepPeer holder = slot.getMember();

            if (index > 0 && slot.getIndex() <= slots.get(index - 1).getIndex()) {
                throw Exceptions.newIllegalArgumentException("The room's slots are not in ascending order: {0}", slots);
            }

            if (holder != null && (findMember(members, holder) == null || findSlot(slots.subList(0, index), holder) != null)) {
                throw Exceptions.newIllegalArgumentException("The slot {0} is held by no member or by a member of another slot.", slot);
            }
        }

        for (int index = 0; index < members.size(); index++) {
            if (findMember(members.subList(0, index), members.get(index).getPeer()) != null) {
                throw Exceptions.newIllegalArgumentException("The room has the member {0} twice.", members.get(index));
            }
        }

        this.map   = map;
        this.slots = List.copyOf(slots);

        this.members  = List.copyOf(members);
        this.capacity = capacity;

        this.options = options;
        this.rules   = rules;
    }

    /**
     * @return the room's map
     */
    public @NotNull MapReference getMap() {
        return this.map;
    }

    /**
     * @return the player slots in ascending index order
     */
    public @NotNull List<@NotNull RoomSlot> getSlots() {
        return this.slots;
    }

    /**
     * @return the members in the order they joined, the host first
     */
    public @NotNull List<@NotNull RoomMember> getMembers() {
        return this.members;
    }

    /**
     * @return the members the room takes at most, the host included
     */
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * @return the game options
     */
    public @NotNull GameOptions getOptions() {
        return this.options;
    }

    /**
     * @return the rules of the game's session
     */
    public @NotNull SessionRules getRules() {
        return this.rules;
    }

    /**
     * @return the host, or {@code null} while the room has no member
     */
    public @Nullable RoomMember getHost() {
        return this.members.isEmpty() ? null : this.members.getFirst();
    }

    /**
     * @return {@code true} if the room takes no more members, {@code false} otherwise
     */
    public boolean isFull() {
        return this.members.size() >= this.capacity;
    }

    /**
     * Finds a member.
     *
     * @param peer the member's participant
     * @return the member, or {@code null} if the room has none of the participant
     */
    public @Nullable RoomMember findMember(@NotNull LockstepPeer peer) {
        return findMember(this.members, peer);
    }

    /**
     * Finds a slot.
     *
     * @param index the slot index
     * @return the slot, or {@code null} if the room has no slot of the index
     */
    public @Nullable RoomSlot findSlot(int index) {
        for (RoomSlot slot : this.slots) {
            if (slot.getIndex() == index) {
                return slot;
            }
        }

        return null;
    }

    /**
     * Finds the slot a member plays.
     *
     * @param member the member
     * @return the slot, or {@code null} if the member observes
     */
    public @Nullable RoomSlot findSlot(@NotNull RoomMember member) {
        return findSlot(this.slots, member.getPeer());
    }

    /**
     * Checks whether a member observes: it plays no slot.
     *
     * @param member the member
     * @return {@code true} if the member observes, {@code false} if it plays a slot
     */
    public boolean isObserver(@NotNull RoomMember member) {
        return this.findSlot(member) == null;
    }

    /**
     * @return the members that play no slot, in the room's order
     */
    public @NotNull List<@NotNull RoomMember> getObservers() {
        List<RoomMember> observers = new ArrayList<>();

        for (RoomMember member : this.members) {
            if (this.isObserver(member)) {
                observers.add(member);
            }
        }

        return observers;
    }


    /**
     * Returns this room with a member joined: it takes the first open slot, or observes if no slot is open.
     *
     * @param member the member, of a participant the room does not have
     * @return a copy of this room with the member
     * @throws IllegalArgumentException if the room has the participant already or is full
     */
    public @NotNull RoomState withJoined(@NotNull RoomMember member) {
        List<RoomMember> joined = new ArrayList<>(this.members);
        List<RoomSlot> placed = new ArrayList<>(this.slots);

        joined.add(member);

        for (int index = 0; index < placed.size(); index++) {
            if (placed.get(index).getState() == SlotState.OPEN) {
                placed.set(index, placed.get(index).withMember(member.getPeer()));

                break;
            }
        }

        return new RoomState(this.map, placed, joined, this.capacity, this.options, this.rules);
    }

    /**
     * Returns this room without a member: its slot opens.
     *
     * @param peer the member's participant
     * @return a copy of this room without the member, or this room if it has no member of the participant
     */
    public @NotNull RoomState withoutMember(@NotNull LockstepPeer peer) {
        RoomMember member = this.findMember(peer);

        if (member == null) {
            return this;
        }

        List<RoomMember> remaining = new ArrayList<>(this.members);
        List<RoomSlot> freed = new ArrayList<>(this.slots);

        remaining.remove(member);
        freed.replaceAll(slot -> slot.getMember() == peer ? slot.withState(SlotState.OPEN) : slot);

        return new RoomState(this.map, freed, remaining, this.capacity, this.options, this.rules);
    }

    /**
     * Returns this room with a member replaced, the member of the same participant.
     *
     * @param member the changed member
     * @return a copy of this room with the member
     * @throws IllegalArgumentException if the room has no member of the participant
     */
    public @NotNull RoomState withMember(@NotNull RoomMember member) {
        List<RoomMember> changed = new ArrayList<>(this.members);
        int index = changed.indexOf(this.findMember(member.getPeer()));

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("The room has no member {0}.", member);
        }

        changed.set(index, member);

        return new RoomState(this.map, this.slots, changed, this.capacity, this.options, this.rules);
    }

    /**
     * Returns this room with a slot replaced, the slot of the same index.
     *
     * @param slot the changed slot
     * @return a copy of this room with the slot
     * @throws IllegalArgumentException if the room has no slot of the index, or the slot's member is no member or plays another slot
     */
    public @NotNull RoomState withSlot(@NotNull RoomSlot slot) {
        List<RoomSlot> changed = new ArrayList<>(this.slots);
        int index = changed.indexOf(this.findSlot(slot.getIndex()));

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("The room has no slot {0}.", slot.getIndex());
        }

        changed.set(index, slot);

        return new RoomState(this.map, changed, this.members, this.capacity, this.options, this.rules);
    }

    /**
     * Returns this room on another map: no member has answered for it yet and no member is ready.
     *
     * @param changed the map
     * @return a copy of this room on the map
     */
    public @NotNull RoomState withMap(@NotNull MapReference changed) {
        List<RoomMember> unready = new ArrayList<>(this.members.size());

        for (RoomMember member : this.members) {
            unready.add(member.withMapState(LobbyMapState.UNKNOWN).withReady(false));
        }

        return new RoomState(changed, this.slots, unready, this.capacity, this.options, this.rules);
    }

    /**
     * Returns this room with other game options; no member is ready.
     *
     * @param changed the game options
     * @return a copy of this room with the options
     */
    public @NotNull RoomState withOptions(@NotNull GameOptions changed) {
        return new RoomState(this.map, this.slots, this.members, this.capacity, changed, this.rules).withReadyCleared();
    }

    /**
     * Returns this room with other rules of the game's session; no member is ready.
     *
     * @param changed the rules
     * @return a copy of this room with the rules
     */
    public @NotNull RoomState withRules(@NotNull SessionRules changed) {
        return new RoomState(this.map, this.slots, this.members, this.capacity, this.options, changed).withReadyCleared();
    }

    /**
     * @return a copy of this room in which no member is ready
     */
    public @NotNull RoomState withReadyCleared() {
        List<RoomMember> unready = new ArrayList<>(this.members.size());

        for (RoomMember member : this.members) {
            unready.add(member.withReady(false));
        }

        return new RoomState(this.map, this.slots, unready, this.capacity, this.options, this.rules);
    }

    /**
     * Creates the game setup of the room: its map, a player of every slot a member or a computer player plays (with the slot's team, colour and
     * faction; {@code null} for a slot without faction) and its options.
     *
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     */
    public @NotNull GameSetup createSetup(long seed) {
        GameSetup.Builder builder = new GameSetup.Builder(this.map);

        for (RoomSlot slot : this.slots) {
            if (slot.isPlayed()) {
                builder.addPlayer(slot.createPlayerSlot(null));
            }
        }

        return builder.setOptions(this.options).setSeed(seed).build();
    }

    /**
     * Compares two rooms by their map, slots, members, capacity, options and rules.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link RoomState} with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof RoomState room && this.map.isSameMap(room.map) && this.slots.equals(room.slots) &&
               this.members.equals(room.members) && this.capacity == room.capacity &&
               isSameOptions(this.options, room.options) && isSameRules(this.rules, room.rules);
    }

    /**
     * @return the hash code of the map name, the slots, the members and the capacity
     */
    @Override
    public int hashCode() {
        int hash = this.map.getName().hashCode();

        hash = HASH_MULTIPLIER * hash + this.slots.hashCode();
        hash = HASH_MULTIPLIER * hash + this.members.hashCode();

        return HASH_MULTIPLIER * hash + Objects.hashCode(this.capacity);
    }

    /**
     * @return the map, the slots and the members, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "RoomState[" + this.map.getName() + ", " + this.slots + ", " + this.members + ", capacity " + this.capacity + ", " + this.rules + "]";
    }
}

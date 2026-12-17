package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameOption;
import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Asks to change a room ({@link RoomState}): a member takes a slot or observes, says it is ready, or chooses the faction, team or colour of its
 * slot; the host also opens, closes or gives a slot to a computer player, sets the faction, team or colour of a computer slot, swaps what holds
 * two slots, and changes the map, the game options and the session rules.
 * <p>
 * The host applies a change only if its {@link RoomRules} allow it ({@link RoomRules#allows}), as the rules resolve it
 * ({@link RoomRules#resolve}); the engine's default checks are {@link #isAllowed}. A change that affects a member's slot clears the member's
 * ready flag; a change of the map, the options or the rules clears every ready flag.
 */
public abstract sealed class RoomChange {
    static final int TAKE_SLOT_CODE = 1;
    static final int OBSERVE_CODE = 2;
    static final int READY_CODE = 3;
    static final int FACTION_CODE = 4;
    static final int TEAM_CODE = 5;
    static final int COLOR_CODE = 6;
    static final int SLOT_STATE_CODE = 7;
    static final int MAP_CODE = 8;
    static final int OPTIONS_CODE = 9;
    static final int RULES_CODE = 10;
    static final int SWAP_SLOTS_CODE = 11;

    /**
     * Asks for a member to play an open slot; its former slot opens.
     */
    public static final class TakeSlot extends RoomChange {
        private final int slotIndex;

        TakeSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        /**
         * @return the index of the slot
         */
        public int getSlotIndex() {
            return this.slotIndex;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot slot = room.findSlot(this.slotIndex);

            return slot != null && slot.getState() == SlotState.OPEN;
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot slot = room.findSlot(this.slotIndex);
            RoomState freed = new Observe().apply(room, member);

            return slot == null ? freed : freed.withSlot(slot.withMember(member.getPeer()));
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return TAKE_SLOT_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            output.writeShort(this.slotIndex);
        }
    }

    /**
     * Asks for a member to observe: its slot opens.
     */
    public static final class Observe extends RoomChange {
        Observe() {
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            return true;
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot slot = room.findSlot(member);
            RoomState unready = room.withMember(member.withReady(false));

            return slot == null ? unready : unready.withSlot(slot.withState(SlotState.OPEN));
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return OBSERVE_CODE;
        }

        /**
         * Writes the change's body after its code: none.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) {
        }
    }

    /**
     * Says whether a member is ready to start; a member is ready only once it has the room's map.
     */
    public static final class SetReady extends RoomChange {
        private final boolean ready;

        SetReady(boolean ready) {
            this.ready = ready;
        }

        /**
         * @return {@code true} if the member is ready, {@code false} otherwise
         */
        public boolean isReady() {
            return this.ready;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            return !this.ready || member.getMapState() == LobbyMapState.PRESENT;
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            return room.withMember(member.withReady(this.ready));
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return READY_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            output.writeBoolean(this.ready);
        }
    }

    /**
     * Changes a value of one slot: the member's own slot, or for the host also a computer or open slot.
     */
    public abstract static sealed class SlotChange extends RoomChange {
        private final int slotIndex;

        private SlotChange(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        /**
         * @return the index of the slot
         */
        public int getSlotIndex() {
            return this.slotIndex;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot slot = room.findSlot(this.slotIndex);
            RoomMember host = room.getHost();

            return slot != null && (slot.getMember() == member.getPeer() ||
                                    slot.getState() != SlotState.HUMAN && host != null && host.getPeer() == member.getPeer());
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot slot = room.findSlot(this.slotIndex);

            if (slot == null) {
                return room;
            }

            RoomState changed = room.withSlot(this.change(slot));
            RoomMember holder = slot.getMember() == null ? null : changed.findMember(slot.getMember());

            return holder == null ? changed : changed.withMember(holder.withReady(false));
        }

        /**
         * Changes the slot.
         *
         * @param slot the slot
         * @return the changed slot
         */
        abstract @NotNull RoomSlot change(@NotNull RoomSlot slot);
    }

    /**
     * Chooses the faction of a slot.
     */
    public static final class SetFaction extends SlotChange {
        private final @Nullable Faction faction;

        SetFaction(int slotIndex, @Nullable Faction faction) {
            super(slotIndex);

            this.faction = faction;
        }

        /**
         * @return the faction, or {@code null} for one the rules choose at the start
         */
        public @Nullable Faction getFaction() {
            return this.faction;
        }

        /**
         * Changes the slot.
         *
         * @param slot the slot
         * @return the changed slot
         */
        @Override
        @NotNull RoomSlot change(@NotNull RoomSlot slot) {
            return slot.withFaction(this.faction);
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return FACTION_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            output.writeShort(this.getSlotIndex());
            codec.writeFaction(this.faction, output);
        }
    }

    /**
     * Chooses the team of a slot.
     */
    public static final class SetTeam extends SlotChange {
        private final int team;

        SetTeam(int slotIndex, int team) {
            super(slotIndex);

            this.team = team;
        }

        /**
         * @return the team
         */
        public int getTeam() {
            return this.team;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            return this.team >= 0 && this.team <= RoomSlot.MAXIMUM_VALUE && super.isAllowed(room, member);
        }

        /**
         * Changes the slot.
         *
         * @param slot the slot
         * @return the changed slot
         */
        @Override
        @NotNull RoomSlot change(@NotNull RoomSlot slot) {
            return slot.withTeam(this.team);
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return TEAM_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            output.writeShort(this.getSlotIndex());
            output.writeShort(this.team);
        }
    }

    /**
     * Chooses the colour of a slot; by default no two slots share a colour.
     */
    public static final class SetColor extends SlotChange {
        private final int colorIndex;

        SetColor(int slotIndex, int colorIndex) {
            super(slotIndex);

            this.colorIndex = colorIndex;
        }

        /**
         * @return the index of the player colour
         */
        public int getColorIndex() {
            return this.colorIndex;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            for (RoomSlot slot : room.getSlots()) {
                if (slot.getIndex() != this.getSlotIndex() && slot.getColorIndex() == this.colorIndex) {
                    return false;
                }
            }

            return this.colorIndex >= 0 && this.colorIndex <= RoomSlot.MAXIMUM_VALUE && super.isAllowed(room, member);
        }

        /**
         * Changes the slot.
         *
         * @param slot the slot
         * @return the changed slot
         */
        @Override
        @NotNull RoomSlot change(@NotNull RoomSlot slot) {
            return slot.withColorIndex(this.colorIndex);
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return COLOR_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            output.writeShort(this.getSlotIndex());
            output.writeShort(this.colorIndex);
        }
    }

    /**
     * Opens or closes a slot no member plays, or gives it to a computer player; only the host.
     */
    public static final class SetSlotState extends RoomChange {
        private final int slotIndex;
        private final @NotNull SlotState state;

        SetSlotState(int slotIndex, @NotNull SlotState state) {
            this.slotIndex = slotIndex;
            this.state     = state;
        }

        /**
         * @return the index of the slot
         */
        public int getSlotIndex() {
            return this.slotIndex;
        }

        /**
         * @return the slot's new state, not {@link SlotState#HUMAN}
         */
        public @NotNull SlotState getState() {
            return this.state;
        }

        /**
         * @return {@code true}: only the host makes the change
         */
        @Override
        public boolean isHostChange() {
            return true;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot slot = room.findSlot(this.slotIndex);

            return this.state != SlotState.HUMAN && slot != null && slot.getState() != SlotState.HUMAN;
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot slot = room.findSlot(this.slotIndex);

            return slot == null ? room : room.withSlot(slot.withState(this.state));
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return SLOT_STATE_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            output.writeShort(this.slotIndex);
            output.writeByte(this.state.getCode());
        }
    }

    /**
     * Swaps what holds two slots: a member, a computer player, an open or a closed slot. Each slot keeps its team, colour and faction, and a
     * moved member is not ready. Only the host.
     */
    public static final class SwapSlots extends RoomChange {
        /**
         * Returns a slot held as another slot is held: by its state and member.
         */
        private static @NotNull RoomSlot holdAs(@NotNull RoomSlot slot, @NotNull RoomSlot holder) {
            return new RoomSlot(slot.getIndex(), holder.getState(), holder.getMember(), slot.getTeam(), slot.getColorIndex(), slot.getFaction());
        }

        /**
         * Returns a room whose member of a peer is not ready.
         */
        private static @NotNull RoomState unready(@NotNull RoomState room, @Nullable LockstepPeer peer) {
            RoomMember moved = peer == null ? null : room.findMember(peer);

            return moved == null ? room : room.withMember(moved.withReady(false));
        }


        private final int firstSlotIndex;
        private final int secondSlotIndex;

        SwapSlots(int firstSlotIndex, int secondSlotIndex) {
            this.firstSlotIndex  = firstSlotIndex;
            this.secondSlotIndex = secondSlotIndex;
        }

        /**
         * @return the index of the first slot
         */
        public int getFirstSlotIndex() {
            return this.firstSlotIndex;
        }

        /**
         * @return the index of the second slot
         */
        public int getSecondSlotIndex() {
            return this.secondSlotIndex;
        }

        /**
         * @return {@code true}: only the host makes the change
         */
        @Override
        public boolean isHostChange() {
            return true;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            return this.firstSlotIndex != this.secondSlotIndex && room.findSlot(this.firstSlotIndex) != null &&
                   room.findSlot(this.secondSlotIndex) != null;
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            RoomSlot first = room.findSlot(this.firstSlotIndex);
            RoomSlot second = room.findSlot(this.secondSlotIndex);

            if (first == null || second == null || first == second) {
                return room;
            }

            List<RoomSlot> slots = new ArrayList<>(room.getSlots());

            slots.replaceAll(slot -> slot == first ? holdAs(first, second) : slot == second ? holdAs(second, first) : slot);

            RoomState swapped = new RoomState(room.getMap(), slots, room.getMembers(), room.getCapacity(), room.getOptions(), room.getRules());

            return unready(unready(swapped, first.getMember()), second.getMember());
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return SWAP_SLOTS_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            output.writeShort(this.firstSlotIndex);
            output.writeShort(this.secondSlotIndex);
        }
    }

    /**
     * Changes the room's map; only the host, with a map it has.
     */
    public static final class SetMap extends RoomChange {
        private final @NotNull MapReference map;

        SetMap(@NotNull MapReference map) {
            this.map = map;
        }

        /**
         * @return the map
         */
        public @NotNull MapReference getMap() {
            return this.map;
        }

        /**
         * @return {@code true}: only the host makes the change
         */
        @Override
        public boolean isHostChange() {
            return true;
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            return room.withMap(this.map);
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return MAP_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            codec.writeMap(this.map, output);
        }
    }

    /**
     * Sets game options of the room, keeping the others; only the host. The setup codec must know the options and their values.
     */
    public static final class SetOptions extends RoomChange {
        private static void copy(@NotNull GameOptions options, @NotNull GameOptions.Builder builder) {
            for (int index = 0; index < options.getCount(); index++) {
                copyOption(options, options.getOption(index), builder);
            }
        }

        private static <T> void copyOption(@NotNull GameOptions options, @NotNull GameOption<T> option, @NotNull GameOptions.Builder builder) {
            builder.set(option, options.get(option));
        }


        private final @NotNull GameOptions values;

        SetOptions(@NotNull GameOptions values) {
            this.values = values;
        }

        /**
         * @return the option values to set
         */
        public @NotNull GameOptions getValues() {
            return this.values;
        }

        /**
         * @return {@code true}: only the host makes the change
         */
        @Override
        public boolean isHostChange() {
            return true;
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            GameOptions.Builder builder = new GameOptions.Builder();

            copy(room.getOptions(), builder);
            copy(this.values, builder);

            return room.withOptions(builder.build());
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return OPTIONS_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            codec.writeOptions(this.values, output);
        }
    }

    /**
     * Changes the rules of the game's session; only the host. Every value must fit the room message.
     */
    public static final class SetRules extends RoomChange {
        private final @NotNull SessionRules rules;

        SetRules(@NotNull SessionRules rules) {
            this.rules = rules;
        }

        /**
         * @return the rules
         */
        public @NotNull SessionRules getRules() {
            return this.rules;
        }

        /**
         * @return {@code true}: only the host makes the change
         */
        @Override
        public boolean isHostChange() {
            return true;
        }

        /**
         * Checks the change by the engine's default rules.
         *
         * @param room   the room
         * @param member the member that asks
         * @return {@code true} if the change is allowed, {@code false} otherwise
         */
        @Override
        public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
            return LobbyCodec.fitsWire(this.rules);
        }

        /**
         * Applies the change to a room without checking it.
         *
         * @param room   the room
         * @param member the member that asks
         * @return the changed room
         */
        @Override
        public @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member) {
            return room.withRules(this.rules);
        }

        /**
         * @return the change's code on the wire
         */
        @Override
        int getCode() {
            return RULES_CODE;
        }

        /**
         * Writes the change's body after its code.
         */
        @Override
        void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException {
            LobbyCodec.writeRules(this.rules, output);
        }
    }

    /**
     * Creates a {@link RoomChange} instance for a member to play an open slot.
     *
     * @param slot the slot, one of the room's
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange takeSlot(@NotNull RoomSlot slot) {
        return new TakeSlot(slot.getIndex());
    }

    /**
     * Creates a {@link RoomChange} instance for a member to observe.
     *
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange observe() {
        return new Observe();
    }

    /**
     * Creates a {@link RoomChange} instance of a member's ready flag.
     *
     * @param ready {@code true} if the member is ready, {@code false} otherwise
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange ready(boolean ready) {
        return new SetReady(ready);
    }

    /**
     * Creates a {@link RoomChange} instance of a slot's faction.
     *
     * @param slot    the slot, one of the room's
     * @param faction the faction, or {@code null} for one the rules choose at the start
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange faction(@NotNull RoomSlot slot, @Nullable Faction faction) {
        return new SetFaction(slot.getIndex(), faction);
    }

    /**
     * Creates a {@link RoomChange} instance of a slot's team.
     *
     * @param slot the slot, one of the room's
     * @param team the team
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange team(@NotNull RoomSlot slot, int team) {
        return new SetTeam(slot.getIndex(), team);
    }

    /**
     * Creates a {@link RoomChange} instance of a slot's colour.
     *
     * @param slot       the slot, one of the room's
     * @param colorIndex the index of the player colour
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange color(@NotNull RoomSlot slot, int colorIndex) {
        return new SetColor(slot.getIndex(), colorIndex);
    }

    /**
     * Creates a {@link RoomChange} instance of a slot no member plays: open, closed or a computer player.
     *
     * @param slot  the slot, one of the room's
     * @param state the slot's new state, not {@link SlotState#HUMAN}
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange slotState(@NotNull RoomSlot slot, @NotNull SlotState state) {
        return new SetSlotState(slot.getIndex(), state);
    }

    /**
     * Creates a {@link RoomChange} instance that swaps what holds two slots.
     *
     * @param first  the first slot, one of the room's
     * @param second the second slot, one of the room's
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange swapSlots(@NotNull RoomSlot first, @NotNull RoomSlot second) {
        return new SwapSlots(first.getIndex(), second.getIndex());
    }

    /**
     * Creates a {@link RoomChange} instance of the room's map.
     *
     * @param map the map
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange map(@NotNull MapReference map) {
        return new SetMap(map);
    }

    /**
     * Creates a {@link RoomChange} instance of a game option.
     *
     * @param <T>    the value type
     * @param option the option
     * @param value  the value
     * @return the created {@link RoomChange} instance
     */
    public static <T> @NotNull RoomChange option(@NotNull GameOption<T> option, @NotNull T value) {
        return new SetOptions(new GameOptions.Builder().set(option, value).build());
    }

    /**
     * Creates a {@link RoomChange} instance of game options.
     *
     * @param values the option values to set
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange options(@NotNull GameOptions values) {
        return new SetOptions(values);
    }

    /**
     * Creates a {@link RoomChange} instance of the rules of the game's session.
     *
     * @param rules the rules
     * @return the created {@link RoomChange} instance
     */
    public static @NotNull RoomChange rules(@NotNull SessionRules rules) {
        return new SetRules(rules);
    }


    private RoomChange() {
    }

    /**
     * @return {@code true} if only the host makes the change, {@code false} if every member may
     */
    public boolean isHostChange() {
        return false;
    }

    /**
     * Checks the change by the engine's default rules: the slot exists and is open, the member owns the slot (the host also a slot no member
     * plays), a ready member has the map, a colour is free, a slot of a member is not opened, closed or given away, two swapped slots exist and
     * differ, and the rules fit the room message. Who may make a host change is the lobby's check.
     *
     * @param room   the room
     * @param member the member that asks
     * @return {@code true} if the change is allowed, {@code false} otherwise
     */
    public boolean isAllowed(@NotNull RoomState room, @NotNull RoomMember member) {
        return true;
    }

    /**
     * Applies the change to a room without checking it.
     *
     * @param room   the room
     * @param member the member that asks
     * @return the changed room
     */
    public abstract @NotNull RoomState apply(@NotNull RoomState room, @NotNull RoomMember member);

    /**
     * @return the change's code on the wire
     */
    abstract int getCode();

    /**
     * Writes the change's body after its code.
     */
    abstract void writeBody(@NotNull GameSetupCodec codec, @NotNull DataOutput output) throws IOException;

    /**
     * @return the change's kind, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.getClass().getSimpleName();
    }
}

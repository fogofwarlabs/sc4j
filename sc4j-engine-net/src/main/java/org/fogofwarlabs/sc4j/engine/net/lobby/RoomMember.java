package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes one member of a room: the participant it will be in the game (the host has peer number {@code 0}), its name, whether it is ready
 * to start, whether it has the room's map and how much of the map it received, in percent. The slot it plays is the room's
 * ({@link RoomState#findSlot(RoomMember)}); a member without slot observes. A member is immutable; a change makes a new member.
 */
public final class RoomMember {
    /**
     * The map progress of a member that has the map.
     */
    public static final int COMPLETE_MAP_PROGRESS = 100;

    private static final int HASH_MULTIPLIER = 31;

    private final @NotNull LockstepPeer peer;
    private final @NotNull String name;

    private final boolean ready;
    private final @NotNull LobbyMapState mapState;
    private final int mapProgress;

    /**
     * Creates a {@link RoomMember} instance that is not ready and has not answered for the map.
     *
     * @param peer the participant the member will be in the game
     * @param name the member's name
     */
    public RoomMember(@NotNull LockstepPeer peer, @NotNull String name) {
        this(peer, name, false, LobbyMapState.UNKNOWN);
    }

    /**
     * Creates a {@link RoomMember} instance whose map progress follows its map state: {@value #COMPLETE_MAP_PROGRESS} with the map, {@code 0}
     * otherwise.
     *
     * @param peer     the participant the member will be in the game
     * @param name     the member's name
     * @param ready    {@code true} if the member is ready to start, {@code false} otherwise
     * @param mapState whether the member has the room's map
     */
    public RoomMember(@NotNull LockstepPeer peer, @NotNull String name, boolean ready, @NotNull LobbyMapState mapState) {
        this(peer, name, ready, mapState, mapState == LobbyMapState.PRESENT ? COMPLETE_MAP_PROGRESS : 0);
    }

    /**
     * Creates a {@link RoomMember} instance.
     *
     * @param peer        the participant the member will be in the game
     * @param name        the member's name
     * @param ready       {@code true} if the member is ready to start, {@code false} otherwise
     * @param mapState    whether the member has the room's map
     * @param mapProgress how much of the room's map the member received, {@code 0} to {@value #COMPLETE_MAP_PROGRESS} percent
     * @throws IllegalArgumentException if the map progress is out of range
     */
    public RoomMember(@NotNull LockstepPeer peer, @NotNull String name, boolean ready, @NotNull LobbyMapState mapState, int mapProgress) {
        if (mapProgress < 0 || mapProgress > COMPLETE_MAP_PROGRESS) {
            throw Exceptions.newIllegalArgumentException("Invalid map progress: {0}", mapProgress);
        }

        this.peer = peer;
        this.name = name;

        this.ready       = ready;
        this.mapState    = mapState;
        this.mapProgress = mapProgress;
    }

    /**
     * @return the participant the member will be in the game
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the member's name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the member is ready to start, {@code false} otherwise
     */
    public boolean isReady() {
        return this.ready;
    }

    /**
     * @return whether the member has the room's map
     */
    public @NotNull LobbyMapState getMapState() {
        return this.mapState;
    }

    /**
     * @return how much of the room's map the member received, {@code 0} to {@value #COMPLETE_MAP_PROGRESS} percent
     */
    public int getMapProgress() {
        return this.mapProgress;
    }


    /**
     * Returns this member with another ready flag.
     *
     * @param changed {@code true} if the member is ready to start, {@code false} otherwise
     * @return this member if it has the flag, otherwise a copy with it
     */
    public @NotNull RoomMember withReady(boolean changed) {
        return changed == this.ready ? this : new RoomMember(this.peer, this.name, changed, this.mapState, this.mapProgress);
    }

    /**
     * Returns this member with another map state and the map progress that follows it: {@value #COMPLETE_MAP_PROGRESS} with the map,
     * {@code 0} otherwise; a member that does not have the map is not ready.
     *
     * @param changed whether the member has the room's map
     * @return this member if it has the state, otherwise a copy with it
     */
    public @NotNull RoomMember withMapState(@NotNull LobbyMapState changed) {
        return changed == this.mapState ? this : this.withMapState(changed, changed == LobbyMapState.PRESENT ? COMPLETE_MAP_PROGRESS : 0);
    }

    /**
     * Returns this member with another map state and map progress; a member that does not have the map is not ready.
     *
     * @param changed  whether the member has the room's map
     * @param progress how much of the room's map the member received, {@code 0} to {@value #COMPLETE_MAP_PROGRESS} percent
     * @return this member if it has the state and progress, otherwise a copy with them
     * @throws IllegalArgumentException if the progress is out of range
     */
    public @NotNull RoomMember withMapState(@NotNull LobbyMapState changed, int progress) {
        if (changed == this.mapState && progress == this.mapProgress) {
            return this;
        }

        return new RoomMember(this.peer, this.name, this.ready && changed == LobbyMapState.PRESENT, changed, progress);
    }

    /**
     * Compares two members.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link RoomMember} of the same participant with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof RoomMember member && this.peer == member.peer && this.name.equals(member.name) && this.ready == member.ready &&
               this.mapState == member.mapState && this.mapProgress == member.mapProgress;
    }

    /**
     * @return the hash code of the values
     */
    @Override
    public int hashCode() {
        int hash = this.peer.hashCode();

        hash = HASH_MULTIPLIER * hash + this.name.hashCode();
        hash = HASH_MULTIPLIER * hash + Boolean.hashCode(this.ready);
        hash = HASH_MULTIPLIER * hash + this.mapState.ordinal();

        return HASH_MULTIPLIER * hash + this.mapProgress;
    }

    /**
     * @return the name and the participant, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name + " (" + this.peer + ")";
    }
}

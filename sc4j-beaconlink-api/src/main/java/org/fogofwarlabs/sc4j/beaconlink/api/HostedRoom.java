package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds a room a Beacon.Link session publishes. The session keeps it at every registered node and refreshes it before it expires, until
 * {@link #withdraw()} or the session's close. A description longer than the room advertisement allows (a room, host or map name of more than
 * {@value #MAXIMUM_NAME_LENGTH} UTF-8 bytes) is refused.
 */
public interface HostedRoom extends PublishedRoom {
    /**
     * The largest UTF-8 length of the room name, the host name and the map name of a room advertisement.
     */
    int MAXIMUM_NAME_LENGTH = 48;

    /**
     * @return the publication state
     */
    @NotNull HostedRoomState getState();

    /**
     * @return why the room is not published, or {@code null} unless the state is {@link HostedRoomState#FAILED}
     */
    @Nullable LinkFailure findFailure();

    /**
     * Tells that the session checks the password of a private room: a guest proves it with the room's join key before its channel opens.
     *
     * @return {@code true}
     */
    @Override
    default boolean isCheckingPassword() {
        return true;
    }


    /**
     * Replaces the room's description, for example its member count; the privacy stays the room's. The nodes receive the new description with
     * the next poll.
     *
     * @param description the new description
     * @throws IllegalArgumentException if a name is longer than the room advertisement allows
     * @throws IllegalStateException    if the room was withdrawn
     */
    @OpenToMods("Reaches only players of the link.")
    @Override
    void update(@NotNull RoomDescription description);

    /**
     * Takes the channel of the next participant that joined the room: it passed the join check (its session identity and the password match
     * the room's) and its channel opened. Returns at once when none waits.
     *
     * @return the channel, or {@code null} if no joined participant waits
     */
    @Nullable ParticipantChannel acceptChannel();
}

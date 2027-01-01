package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a room a {@link RoomDirectory} publishes: the directory lists it with its description until it is withdrawn or the directory closes.
 */
public interface PublishedRoom {
    /**
     * @return the room's current description; it says the room is private if the room has a password
     */
    @NotNull RoomDescription getDescription();

    /**
     * @return {@code true} if the room was withdrawn, {@code false} while it is published
     */
    boolean isWithdrawn();

    /**
     * Tells whether the network checks the password of every guest of the room before the guest's greeting reaches the host's lobby, so the
     * lobby does not check it again. The default is for a network that does not.
     *
     * @return {@code true} if the network checks the guests' password, {@code false} otherwise
     */
    default boolean isCheckingPassword() {
        return false;
    }


    /**
     * Replaces the room's description, for example its member count; the privacy stays the room's. The directory lists the new description
     * from its next poll on.
     *
     * @param description the new description
     * @throws IllegalArgumentException if the description does not fit the network's room listing
     * @throws IllegalStateException    if the room was withdrawn
     */
    @OpenToMods("Reaches only players who look for rooms.")
    void update(@NotNull RoomDescription description);

    /**
     * Withdraws the room: the directory stops listing it, and on a network whose hosts tell their withdrawals the running searches drop it at
     * once ({@link RoomSearch#isWithdrawn}). Calling it again does nothing.
     */
    @OpenToMods("Reaches only players who look for rooms.")
    void withdraw();
}

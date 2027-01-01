package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.net.discovery.RoomSearch;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one search of a Beacon.Link session for the rooms of the run's mod: the rooms of the mod's topic, of every version of the mod. It lists
 * the topic's rooms at every registered node, page by page, keeps the newest signed advertisement of each room and drops withdrawn and expired
 * ones. It is complete when every node has answered, failed, or settled without a registration.
 */
public interface LinkRoomSearch extends RoomSearch<LinkParticipant> {
    /**
     * @return why no node could be searched, or {@code null} while the search runs or if at least one node answered
     */
    @Nullable LinkFailure findFailure();

    /**
     * @return {@code true} if the search is complete and no node could be searched ({@link #findFailure()}), {@code false} otherwise
     */
    @Override
    default boolean isFailed() {
        return this.findFailure() != null;
    }
}

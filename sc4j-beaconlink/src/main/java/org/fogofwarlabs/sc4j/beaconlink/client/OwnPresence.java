package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerPresence;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerStatus;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceContent;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceStatus;
import org.fogofwarlabs.sc4j.beaconlink.protocol.coordinate.NetworkCoordinate;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.PublishRecordMessage;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireWriter;
import org.fogofwarlabs.sc4j.net.LatencyEstimate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Holds the presence a client's community part publishes for its connection: the status, the away text, whether it appears offline, the
 * signed content and its sequence. The presence is signed again before it expires and at once when its content changes (status, channel,
 * home nodes), in every topic that shows it; a left topic and a closing session get a presence that expires at once, so that the others see
 * the connection leave.
 */
final class OwnPresence {
    private static final long LEAVING_PRESENCE_MILLIS = 5_000L;
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final long MAXIMUM_SEQUENCE = PresenceRecord.MAXIMUM_SEQUENCE;

    /**
     * Converts a presence status of the wire to the status a player is shown with.
     *
     * @param status the presence status
     * @return the player status
     */
    static @NotNull PlayerStatus toPlayerStatus(@NotNull PresenceStatus status) {
        return switch (status) {
            case AVAILABLE -> PlayerStatus.AVAILABLE;
            case AWAY -> PlayerStatus.AWAY;
            case IN_ROOM -> PlayerStatus.IN_ROOM;
            case IN_GAME -> PlayerStatus.IN_GAME;
        };
    }

    private static @NotNull PresenceStatus toPresenceStatus(@NotNull PlayerStatus status) {
        return switch (status) {
            case AVAILABLE -> PresenceStatus.AVAILABLE;
            case AWAY -> PresenceStatus.AWAY;
            case IN_ROOM -> PresenceStatus.IN_ROOM;
            case IN_GAME -> PresenceStatus.IN_GAME;
        };
    }


    private final @NotNull BeaconLinkClient client;
    private final @NotNull PlayerStamp stamp;
    private final byte @NotNull [] identityDigest;

    private @NotNull PresenceStatus status;
    private @NotNull String awayText;
    private boolean appearOffline;

    private @Nullable PresenceContent content;
    private long sequence;
    private long refreshMillis;

    /**
     * Creates an {@link OwnPresence} instance of an available connection; the first {@link #update} signs it.
     *
     * @param client the client
     * @param stamp  the account's player stamp
     */
    OwnPresence(@NotNull BeaconLinkClient client, @NotNull PlayerStamp stamp) {
        this.client         = client;
        this.stamp          = stamp;
        this.identityDigest = Arrays.copyOf(DigestUtils.sha256(client.getFingerprint().getBytes()), PresenceContent.IDENTITY_DIGEST_LENGTH);

        this.status        = PresenceStatus.AVAILABLE;
        this.awayText      = "";
        this.appearOffline = false;

        this.content       = null;
        this.sequence      = 0L;
        this.refreshMillis = Long.MIN_VALUE;
    }

    /**
     * @return the digest of the run's fingerprint that the presence carries: the players whose presence carries the same digest can play together
     */
    byte @NotNull [] getIdentityDigest() {
        return this.identityDigest;
    }

    /**
     * Sets the status the presence shows.
     *
     * @param status the status
     */
    void setStatus(@NotNull PlayerStatus status) {
        this.status = toPresenceStatus(status);
    }

    /**
     * Sets the text the presence shows while it is away.
     *
     * @param text the away text, cut to {@value CommunitySession#MAXIMUM_AWAY_TEXT_LENGTH} UTF-8 bytes; empty for none
     */
    void setAwayText(@NotNull String text) {
        String limited = text;

        while (WireWriter.getTextLength(limited) > CommunitySession.MAXIMUM_AWAY_TEXT_LENGTH) {
            limited = limited.substring(0, limited.offsetByCodePoints(limited.length(), -1));
        }

        this.awayText = limited;
    }

    /**
     * Turns the presence off or on: an offline-appearing connection publishes no presence; turning it off leaves every topic.
     *
     * @param offline whether the connection appears offline
     * @param topics  the community part's topics
     */
    void setAppearOffline(boolean offline, @NotNull Collection<@NotNull CommunityTopic> topics) {
        if (offline && !this.appearOffline) {
            for (CommunityTopic topic : topics) {
                this.leave(topic);
                topic.setOwnPresence(null);
            }
        }

        this.appearOffline = offline;
        this.markChanged();
    }

    /**
     * Creates the presence of this connection as the others see it.
     *
     * @param channel     the first channel the connection takes part in, or {@code null} if none
     * @param deviceCount the number of live connections of the player
     * @return the created {@link PlayerPresence} instance
     */
    @NotNull PlayerPresence createPlayerPresence(@Nullable String channel, int deviceCount) {
        ParticipantIdentity identity = this.client.getIdentity();

        return new PlayerPresence(this.client.getParticipant().getPlayer(), this.client.getDisplayName(), identity.getId(),
                                  identity.getVersion().toString(), true, toPlayerStatus(this.status), this.awayText, channel,
                                  LatencyEstimate.UNKNOWN, deviceCount);
    }


    /**
     * Makes the next {@link #update} sign the presence again, such as after the topics changed.
     */
    void markChanged() {
        this.refreshMillis = Long.MIN_VALUE;
    }

    /**
     * Signs the presence again in every topic that shows it when its content changed or its refresh is due. An offline-appearing connection,
     * or one without home nodes, signs nothing.
     *
     * @param homeNodes  the session's home nodes, which the presence names
     * @param topics     the community part's topics
     * @param channel    the first channel the connection takes part in, empty if none
     * @param whisperKey the public whisper key of this connection
     * @param nowMillis  the protocol clock time
     */
    void update(@NotNull List<@NotNull NodeSession> homeNodes, @NotNull Collection<@NotNull CommunityTopic> topics, @NotNull String channel,
                byte @NotNull [] whisperKey, long nowMillis) {
        if (this.appearOffline || homeNodes.isEmpty()) {
            return;
        }

        List<NodeEndpoint> endpoints = new ArrayList<>(homeNodes.size());

        for (NodeSession node : homeNodes) {
            NodeEndpoint endpoint = node.getEndpoint();

            if (endpoint != null) {
                endpoints.add(endpoint);
            }
        }

        ParticipantIdentity identity = this.client.getIdentity();
        PresenceContent previous = this.content;
        // The coordinate moves with every sample; it is renewed with the presence's refresh only, so that it causes no extra records.
        NetworkCoordinate coordinate = previous == null || nowMillis >= this.refreshMillis
                                       ? this.client.getCoordinates().getSettledCoordinate()
                                       : previous.getCoordinate();
        PresenceContent current = new PresenceContent(this.client.getDisplayName(), identity.getId(), identity.getVersion().toString(),
                                                      this.identityDigest, this.status, this.status == PresenceStatus.AWAY ? this.awayText : "",
                                                      channel, whisperKey,
                                                      endpoints, coordinate);

        if (current.equals(previous) && nowMillis < this.refreshMillis) {
            return;
        }

        long nextSequence = this.takeSequence(nowMillis);
        long expiryMillis = nowMillis + this.client.getConfiguration().getPresenceLifetimeMillis();

        this.content       = current;
        this.refreshMillis = nowMillis + this.client.getConfiguration().getPresenceRefreshMillis();

        for (CommunityTopic topic : topics) {
            if (topic.isPublishingPresence()) {
                topic.setOwnPresence(PresenceRecord.sign(this.client.getKeyPair(), this.stamp, topic.getTopic(), this.client.getConnection(),
                                                         nextSequence, expiryMillis, current));
            }
        }
    }

    /**
     * Sends the home nodes a presence in a topic that expires at once, so that the others see the connection leave the topic. Does nothing
     * while the connection shows no presence there.
     *
     * @param topic the topic
     */
    void leave(@NotNull CommunityTopic topic) {
        PresenceContent current = this.content;

        if (current == null || topic.getOwnPresence() == null) {
            return;
        }

        long nowMillis = this.client.getEpochMillis();
        PresenceRecord leaving = PresenceRecord.sign(this.client.getKeyPair(), this.stamp, topic.getTopic(), this.client.getConnection(),
                                                     this.takeSequence(nowMillis), nowMillis + LEAVING_PRESENCE_MILLIS, current);

        for (NodeSession node : this.client.getNodeSessions().getHomeNodes()) {
            this.client.getRequests().sendOnce(node, new PublishRecordMessage(leaving), false);
        }
    }

    private long takeSequence(long nowMillis) {
        this.sequence = Math.min(MAXIMUM_SEQUENCE, Math.max(this.sequence + 1L, nowMillis / MILLIS_PER_SECOND));

        return this.sequence;
    }
}

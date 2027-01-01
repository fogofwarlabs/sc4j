package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.ChatLineRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.SignOutRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps the topics of a client's community part at its home nodes: subscribes to every topic at every home node and renews the
 * subscriptions, publishes the connection's presence and its account's sign-out where a home node does not hold them, sends the chat lines,
 * and acts on the nodes' answers. A node that lost the client's registration takes a line again once it registered the client anew.
 */
final class TopicRequests implements RequestOwner {
    private static final @NotNull Logger LOGGER = Logger.of(TopicRequests.class);
    private static final long RENEW_DIVISOR = 3L;
    private static final long MILLIS_PER_SECOND = 1000L;

    /**
     * Lists what a request of the community part does.
     */
    private enum Purpose {
        SUBSCRIPTION,
        PRESENCE,
        LINE,
        SIGN_OUT
    }

    /**
     * Holds a request of the community part: what it does, for which topic, with which presence sequence or chat line, and the node's
     * registration count of the client when it was sent.
     */
    private static final class CommunityRequest {
        private final @NotNull Purpose purpose;
        private final @Nullable CommunityTopic topic;
        private final long sequence;
        private final @Nullable ChatLineRecord line;

        private final int registrationCount;

        private CommunityRequest(@NotNull Purpose purpose, @Nullable CommunityTopic topic, long sequence, @Nullable ChatLineRecord line,
                                 int registrationCount) {
            this.purpose  = purpose;
            this.topic    = topic;
            this.sequence = sequence;
            this.line     = line;

            this.registrationCount = registrationCount;
        }
    }


    private final @NotNull BeaconLinkClient client;
    private final @NotNull ClientCommunity community;

    private final @NotNull Map<@NotNull Long, @NotNull CommunityRequest> requests;

    /**
     * Creates a {@link TopicRequests} instance without requests.
     *
     * @param client    the client
     * @param community the community part whose topics the requests keep
     */
    TopicRequests(@NotNull BeaconLinkClient client, @NotNull ClientCommunity community) {
        this.client    = client;
        this.community = community;

        this.requests = new HashMap<>();
    }

    /**
     * Sends a chat line to a home node.
     *
     * @param topic the line's channel topic
     * @param node  the home node
     * @param line  the line
     */
    void sendLine(@NotNull CommunityTopic topic, @NotNull NodeSession node, @NotNull ChatLineRecord line) {
        long request = this.client.getRequests().send(node, new PublishRecordMessage(line), false, this);

        this.requests.put(request, new CommunityRequest(Purpose.LINE, topic, line.getSequence(), line, node.getRegistrationCount()));
    }

    /**
     * Sends what a topic needs at a home node: its subscription when it is due, the connection's presence when the node does not hold it,
     * the lines held for the node's new registration, and the account's sign-out in the player's own topic when the node does not hold it.
     *
     * @param topic     the topic
     * @param node      the home node
     * @param signOut   the sign-out this session's player signed, or {@code null} if it signed none
     * @param nowMillis the protocol clock time
     */
    void maintain(@NotNull CommunityTopic topic, @NotNull NodeSession node, @Nullable SignOutRecord signOut, long nowMillis) {
        CommunityTopic.NodeState state = topic.getNodeState(node);
        int registrationCount = node.getRegistrationCount();
        NodeRequests nodeRequests = this.client.getRequests();

        if (state.isSubscriptionDue(registrationCount, nowMillis)) {
            long request = nodeRequests.send(node, new RecentMessage(topic.getTopic(), state.needsBacklog(registrationCount)), false, this);

            state.startSubscription(request);
            this.requests.put(request, new CommunityRequest(Purpose.SUBSCRIPTION, topic, 0L, null, registrationCount));
        }

        PresenceRecord own = topic.findOwnPresence();

        if (own != null && state.isPresenceDue(own.getSequence(), registrationCount)) {
            long request = nodeRequests.send(node, new PublishRecordMessage(own), false, this);

            state.startPresence(request);
            this.requests.put(request, new CommunityRequest(Purpose.PRESENCE, topic, own.getSequence(), null, registrationCount));
        }

        for (ChatLineRecord line : state.takeHeldLines(registrationCount)) {
            if (line.getExpiryMillis() > nowMillis) {
                this.sendLine(topic, node, line);
            }
        }

        if (signOut != null && topic.getRole() == CommunityTopic.Role.OWN_PLAYER && signOut.getExpiryMillis() > nowMillis &&
            state.isSignOutDue(signOut.getSequence())) {
            long request = nodeRequests.send(node, new PublishRecordMessage(signOut), false, this);

            state.startSignOut(request);
            this.requests.put(request, new CommunityRequest(Purpose.SIGN_OUT, topic, signOut.getSequence(), null, registrationCount));
        }
    }

    /**
     * Called when a node answered a request: the reply came from the node's address, with the node's key, inside the replay window and with
     * a valid signature.
     *
     * @param node      the node
     * @param reply     the reply; its request number is the request's
     * @param nowMillis the protocol clock time
     */
    @Override
    public void onReply(@NotNull NodeSession node, @NotNull Envelope reply, long nowMillis) {
        CommunityRequest request = this.requests.remove(reply.getRequestNumber());

        if (request == null || !(reply.getBody() instanceof ResultMessage result)) {
            return;
        }

        if (result.getStatus() == ResultStatus.NOT_REGISTERED) {
            node.markRegistrationLost(nowMillis);
        }

        CommunityTopic topic = request.topic;

        if (topic == null || !this.community.isCurrent(topic)) {
            return;
        }

        CommunityTopic.NodeState state = topic.getNodeState(node);
        boolean accepted = result.getStatus() == ResultStatus.ACCEPTED || result.getStatus() == ResultStatus.STALE;

        switch (request.purpose) {
            case SUBSCRIPTION -> {
                long lifetimeMillis = result.getValue() * MILLIS_PER_SECOND;

                state.finishSubscription(accepted ? node.getRegistrationCount() : -1,
                                         nowMillis + (accepted && lifetimeMillis > 0L ? lifetimeMillis / RENEW_DIVISOR
                                                                                      : this.client.getConfiguration().getRetryMillis()));

                if (accepted) {
                    topic.markLoaded();
                }
            }
            case PRESENCE -> state.finishPresence(accepted ? request.sequence : CommunityTopic.NOT_PUBLISHED, node.getRegistrationCount());
            case SIGN_OUT -> state.finishSignOut(accepted ? request.sequence : CommunityTopic.NOT_PUBLISHED);
            case LINE -> {
                ChatLineRecord line = request.line;

                // Holds the line until the node registered the client anew.
                if (result.getStatus() == ResultStatus.NOT_REGISTERED && line != null) {
                    state.holdLine(line, request.registrationCount);
                } else if (!accepted) {
                    LOGGER.debug("BEACON.LINK: node {0} refused a chat line: {1}", node, result.getStatus());
                }
            }
        }
    }

    /**
     * Called when a node did not answer a request after every attempt, or answered with another key than the expected one.
     *
     * @param node          the node
     * @param requestNumber the request number
     * @param nowMillis     the protocol clock time
     */
    @Override
    public void onNoAnswer(@NotNull NodeSession node, long requestNumber, long nowMillis) {
        CommunityRequest request = this.requests.remove(requestNumber);
        CommunityTopic topic = request == null ? null : request.topic;

        if (topic == null || !this.community.isCurrent(topic)) {
            return;
        }

        CommunityTopic.NodeState state = topic.getNodeState(node);

        if (request.purpose == Purpose.SUBSCRIPTION && state.getSubscribeRequest() == requestNumber) {
            state.finishSubscription(-1, nowMillis);
        } else if (request.purpose == Purpose.PRESENCE && state.getPresenceRequest() == requestNumber) {
            state.finishPresence(CommunityTopic.NOT_PUBLISHED, -1);
        } else if (request.purpose == Purpose.SIGN_OUT && state.getSignOutRequest() == requestNumber) {
            state.finishSignOut(CommunityTopic.NOT_PUBLISHED);
        }
    }
}

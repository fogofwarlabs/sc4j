package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.topic.TopicKey;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds the friends and the ignore list of a client's community part. A friend's presence is followed in the friend's player topic, which
 * the community part takes part in while the player is a friend. Both lists belong to the account: the run's setup keeps them in shared
 * files (a guest's live in memory for the run), and every process of the account follows the others' changes when the files are read again.
 */
final class ClientContacts {
    private final @NotNull BeaconLinkClient client;
    private final @NotNull ClientCommunity community;

    private final @NotNull List<@NotNull IdentityKey> friends;
    private final @NotNull Set<@NotNull IdentityKey> ignored;

    /**
     * Creates a {@link ClientContacts} instance without friends; {@link #follow} adds the friends the account keeps.
     *
     * @param client    the client
     * @param community the community part whose topics follow the friends
     * @param ignored   the players the account ignores
     */
    ClientContacts(@NotNull BeaconLinkClient client, @NotNull ClientCommunity community, @NotNull List<@NotNull IdentityKey> ignored) {
        this.client    = client;
        this.community = community;

        this.friends = new ArrayList<>();
        this.ignored = new LinkedHashSet<>(ignored);
    }

    /**
     * @return the friends: players whose presence the session follows in their player topics, in the order they were added
     */
    @NotNull List<@NotNull LinkPlayer> getFriends() {
        List<LinkPlayer> players = new ArrayList<>(this.friends.size());

        for (IdentityKey friend : this.friends) {
            players.add(LinkPlayer.of(friend.getBytes()));
        }

        return players;
    }

    /**
     * @return the players the account ignores, the oldest first
     */
    @NotNull List<@NotNull LinkPlayer> getIgnored() {
        List<LinkPlayer> players = new ArrayList<>(this.ignored.size());

        for (IdentityKey player : this.ignored) {
            players.add(LinkPlayer.of(player.getBytes()));
        }

        return players;
    }

    /**
     * Checks whether the account ignores a player.
     *
     * @param player the player's key
     * @return {@code true} if the account ignores the player, {@code false} otherwise
     */
    boolean isIgnored(@NotNull IdentityKey player) {
        return this.ignored.contains(player);
    }


    /**
     * Ignores a player, for every session of the account.
     *
     * @param player the player
     */
    void ignore(@NotNull LinkPlayer player) {
        IdentityKey ignoredPlayer = IdentityKey.of(player.getKey());
        ClientSetup setup = this.client.findSetup();

        this.ignored.add(ignoredPlayer);

        if (setup != null) {
            setup.addIgnored(ignoredPlayer, this.client.getClock().getEpochMillis());
        }
    }

    /**
     * Stops ignoring a player, for every session of the account.
     *
     * @param player the player
     */
    void unignore(@NotNull LinkPlayer player) {
        IdentityKey ignoredPlayer = IdentityKey.of(player.getKey());
        ClientSetup setup = this.client.findSetup();

        this.ignored.remove(ignoredPlayer);

        if (setup != null) {
            setup.removeIgnored(ignoredPlayer, this.client.getClock().getEpochMillis());
        }
    }

    /**
     * Adds a friend: the session follows the player's presence in its player topic. The account keeps its friends (a guest's live in memory
     * for the run).
     *
     * @param player the player
     * @throws IllegalArgumentException if the player is this session's own
     * @throws IllegalStateException    if the session has {@value CommunitySession#MAXIMUM_FRIENDS} friends
     */
    void addFriend(@NotNull LinkPlayer player) {
        IdentityKey friend = IdentityKey.of(player.getKey());

        if (friend.equals(this.client.getKey())) {
            throw Exceptions.newIllegalArgumentException("The session cannot be its own friend.");
        }

        if (this.friends.contains(friend)) {
            return;
        }

        if (this.friends.size() >= CommunitySession.MAXIMUM_FRIENDS) {
            throw Exceptions.newIllegalStateException("The session has {0} friends, the most it may.", CommunitySession.MAXIMUM_FRIENDS);
        }

        this.follow(friend);
        this.store(friend, true);
    }

    /**
     * Removes a friend.
     *
     * @param player the player
     */
    void removeFriend(@NotNull LinkPlayer player) {
        IdentityKey friend = IdentityKey.of(player.getKey());

        if (this.friends.remove(friend)) {
            this.community.removeTopic(TopicKey.ofPlayer(friend));
            this.store(friend, false);
        }
    }

    /**
     * Follows a friend's presence in its player topic, unless the player is this session's own, a friend already, or the session has the most
     * friends.
     *
     * @param friend the friend's key
     */
    void follow(@NotNull IdentityKey friend) {
        if (this.friends.size() < CommunitySession.MAXIMUM_FRIENDS && !friend.equals(this.client.getKey()) && !this.friends.contains(friend)) {
            this.friends.add(friend);
            this.community.addTopic(new CommunityTopic(TopicKey.ofPlayer(friend), CommunityTopic.Role.FRIEND, null));
        }
    }

    private void store(@NotNull IdentityKey friend, boolean added) {
        ClientSetup setup = this.client.findSetup();
        long nowMillis = this.client.getClock().getEpochMillis();

        if (setup == null) {
            return;
        }

        if (added) {
            setup.addFriend(friend, nowMillis);
        } else {
            setup.removeFriend(friend, nowMillis);
        }
    }

    /**
     * Follows the friends and the ignored players the account's other processes added or removed in the shared lists since they were last
     * read.
     *
     * @param nowMillis the protocol clock time
     */
    void followStored(long nowMillis) {
        ClientSetup setup = this.client.findSetup();

        if (setup == null) {
            return;
        }

        if (setup.reloadFriendsWhenDue(nowMillis)) {
            List<IdentityKey> stored = setup.readFriends();

            for (IdentityKey friend : List.copyOf(this.friends)) {
                if (!stored.contains(friend)) {
                    this.friends.remove(friend);
                    this.community.removeTopic(TopicKey.ofPlayer(friend));
                }
            }

            for (IdentityKey friend : stored) {
                this.follow(friend);
            }
        }

        if (setup.reloadIgnoredWhenDue(nowMillis)) {
            this.ignored.clear();
            this.ignored.addAll(setup.readIgnored());
        }
    }
}

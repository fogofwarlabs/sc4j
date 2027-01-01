package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.*;
import org.fogofwarlabs.sc4j.beaconlink.peer.limit.RateLimiter;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.ChatLineRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceContent;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.SignOutRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.*;
import org.fogofwarlabs.sc4j.beaconlink.protocol.topic.*;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.*;

/**
 * Runs the community part of a client ({@link CommunitySession}): the signed presence of the client's connection in the topic of the run's
 * mod, in every joined channel and in its player's own topic ({@link OwnPresence}), the subscriptions to those topics and to the friends'
 * player topics at the client's home nodes (the first registered nodes, at most three; {@link TopicRequests}), the chat lines it sends and
 * gets, whispers ({@link ClientWhispers}), the account's friends and ignore list ({@link ClientContacts}) and the sign-out of the account's
 * other connections ({@link PlayerSignOuts}).
 * <p>
 * The home nodes take part in the topics for the client: they publish its records ({@code PUBLISH_RECORD}), push it every new record of a
 * subscribed topic ({@code GOSSIP}) and the IDs of the last records every round ({@code IHAVE}), which the client asks for when it missed
 * them ({@code IWANT}). A client needs no link to another player's client; the mesh of a topic runs between reachable peers.
 * Every record the client takes is checked first: its topic, its kind, its expiry, its author's signature and stamp; a record seen before is
 * dropped by its ID. A chat line goes to every home node; lines over the chat rate wait in a short queue.
 * <p>
 * A player is shown merged over its connections ({@link #findPresence}): online while any connection's presence is live, in the state of
 * the connection that ranks highest ({@link ShownState}). The player's own other connections are followed in its own topic like any player's,
 * and so is a sign-out ({@link SignOutRecord}): one of another connection of the player that names another connection and is dated after
 * this connection started ends this session ({@link BeaconLinkClient#signOut}). A sign-out the session takes in a player topic drops at once
 * the presences of the connections it ends from every topic and keeps dropping them while it lives.
 */
final class ClientCommunity implements CommunitySession {
    private static final @NotNull Logger LOGGER = Logger.of(ClientCommunity.class);
    private static final int MAXIMUM_QUEUED_LINES = 8;
    private static final int SEEN_CAPACITY = 4096;
    private static final @NotNull Comparator<@NotNull PlayerPresence> MEMBER_ORDER = Comparator.comparing(PlayerPresence::getTaggedName,
                                                                                                          String.CASE_INSENSITIVE_ORDER);

    /**
     * Lists the states a player's merged presence shows, lowest first: of the player's connections, the one whose state ranks highest gives
     * the shown state, mod and away text.
     */
    private enum ShownState {
        AWAY,
        IN_LAUNCHER,
        IN_MOD,
        IN_ROOM,
        IN_GAME;

        private static @NotNull ShownState of(@NotNull PlayerPresence presence) {
            return switch (presence.getStatus()) {
                case AWAY -> AWAY;
                case AVAILABLE -> presence.isInLauncher() ? IN_LAUNCHER : IN_MOD;
                case IN_ROOM -> IN_ROOM;
                case IN_GAME -> IN_GAME;
            };
        }
    }

    /**
     * Holds a chat line that waits for the chat rate.
     */
    private static final class QueuedLine {
        private final @NotNull ClientChatChannel channel;
        private final @NotNull String text;
        private final boolean emote;

        private QueuedLine(@NotNull ClientChatChannel channel, @NotNull String text, boolean emote) {
            this.channel = channel;
            this.text    = text;
            this.emote   = emote;
        }
    }

    private static @NotNull ChatLine toChatLine(@NotNull ChatLineRecord line) {
        ChatLineKind kind = line.isEmote() ? ChatLineKind.EMOTE : ChatLineKind.SAY;

        return new ChatLine(LinkPlayer.of(line.getAuthor().getBytes()), line.getDisplayName(), kind, line.getText(), line.getTimestampMillis());
    }

    private static void checkText(@NotNull String text) {
        if (text.isEmpty() || WireWriter.getTextLength(text) > ChatChannel.MAXIMUM_TEXT_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A line has 1..{0} UTF-8 bytes, not {1}.",
                                                         ChatChannel.MAXIMUM_TEXT_LENGTH, WireWriter.getTextLength(text));
        }
    }


    private final @NotNull BeaconLinkClient client;
    private final @NotNull PlayerStamp stamp;

    private final @NotNull OwnPresence presence;
    private final @NotNull ClientContacts contacts;
    private final @NotNull ClientWhispers whispers;
    private final @NotNull PlayerSignOuts signOuts;
    private final @NotNull TopicRequests topicRequests;

    private final @NotNull LinkedHashMap<@NotNull TopicKey, @NotNull CommunityTopic> topics;
    private final @NotNull List<@NotNull ClientChatChannel> channels;

    private final @NotNull List<@NotNull CommunityListener> listeners;

    private final @NotNull LinkedHashMap<@NotNull RecordId, @NotNull Long> seen;

    private final @NotNull RateLimiter<@NotNull IdentityKey> chatLimits;
    private final @NotNull Deque<@NotNull QueuedLine> queuedLines;
    private long lineSequence;

    /**
     * Creates a {@link ClientCommunity} instance: the client takes part in its mod's topic and its own player topic, and follows the friends
     * the account keeps.
     *
     * @param client    the client
     * @param stamp     the account's player stamp
     * @param keyRandom the source of the whisper keys
     * @param friends   the friends the account keeps
     * @param ignored   the players the account ignores
     */
    ClientCommunity(@NotNull BeaconLinkClient client, @NotNull PlayerStamp stamp, @NotNull SecureRandom keyRandom,
                    @NotNull List<@NotNull IdentityKey> friends, @NotNull List<@NotNull IdentityKey> ignored) {
        this.client = client;
        this.stamp  = stamp;

        this.presence      = new OwnPresence(client, stamp);
        this.contacts      = new ClientContacts(client, this, ignored);
        this.whispers      = new ClientWhispers(client, this, keyRandom);
        this.signOuts      = new PlayerSignOuts(client);
        this.topicRequests = new TopicRequests(client, this);

        this.topics   = new LinkedHashMap<>();
        this.channels = new ArrayList<>();

        this.listeners = new ArrayList<>();

        this.seen = new LinkedHashMap<>();

        this.chatLimits   = new RateLimiter<>(1, client.getConfiguration().getChatBurst(), client.getConfiguration().getChatRate());
        this.queuedLines  = new ArrayDeque<>();
        this.lineSequence = 0L;

        this.addTopic(new CommunityTopic(client.getTopic(), CommunityTopic.Role.MOD, null));
        this.addTopic(new CommunityTopic(TopicKey.ofPlayer(client.getKey()), CommunityTopic.Role.OWN_PLAYER, null));

        for (IdentityKey friend : friends) {
            this.contacts.follow(friend);
        }
    }

    /**
     * Returns this session's own presence as the others see it from this connection. Its connection count is this connection and the others
     * the session sees in the account's own topic.
     *
     * @return this session's own presence as the others see it
     */
    @Override
    public @NotNull PlayerPresence getSelf() {
        int devices = 1;

        for (PresenceRecord record : this.collectPresences(this.client.getKey(), this.client.getEpochMillis())) {
            if (record.getConnection() != this.client.getConnection()) {
                devices++;
            }
        }

        return this.createOwnPresence(devices);
    }

    private @NotNull PlayerPresence createOwnPresence(int deviceCount) {
        return this.presence.createPlayerPresence(this.listChannelNames(), deviceCount);
    }

    private @NotNull List<@NotNull String> listChannelNames() {
        return this.channels.stream().map(ClientChatChannel::getName).toList();
    }

    /**
     * @return the channels the session takes part in, in the order it joined them
     */
    @Override
    public @NotNull List<@NotNull ChatChannel> getChannels() {
        return List.copyOf(this.channels);
    }

    /**
     * Lists the channels the session knows of: the channels named in the presences of the players of its mod and of its channels, and its
     * own channels.
     *
     * @return the channels, the most members first, then by name
     */
    @Override
    public @NotNull List<@NotNull ChannelSummary> listChannels() {
        long nowMillis = this.client.getEpochMillis();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, Set<IdentityKey>> members = new HashMap<>();

        for (ClientChatChannel channel : this.channels) {
            String key = channel.getName().toLowerCase(Locale.ROOT);

            names.putIfAbsent(key, channel.getName());
            members.computeIfAbsent(key, ignored -> new HashSet<>()).add(this.client.getKey());
        }

        for (CommunityTopic topic : this.topics.values()) {
            for (PresenceRecord record : topic.getPresences(nowMillis)) {
                for (String channel : record.getContent().getChannels()) {
                    String key = channel.toLowerCase(Locale.ROOT);

                    names.putIfAbsent(key, channel);
                    members.computeIfAbsent(key, ignored -> new HashSet<>()).add(record.getAuthor());
                }
            }
        }

        List<ChannelSummary> summaries = new ArrayList<>();

        for (Map.Entry<String, String> name : names.entrySet()) {
            summaries.add(new ChannelSummary(name.getValue(), members.get(name.getKey()).size()));
        }

        summaries.sort(Comparator.comparingInt(ChannelSummary::getMemberCount).reversed().thenComparing(ChannelSummary::getName));

        return summaries;
    }

    /**
     * Finds the presence of a player the session sees in any of its topics, merged over the player's connections (the launcher, a game,
     * another computer): the player is online while any connection's presence is live, and shows the state of the connection that ranks
     * highest (in a game, in a room, online in a mod, in the launcher, away), with that connection's mod and away text, and the number of its
     * live connections ({@link PlayerPresence#getDeviceCount()}). The session's own player is merged the same way with this session's
     * presence.
     *
     * @param player the player
     * @return the merged presence, or {@code null} if the session holds no live presence of the player
     */
    @Override
    public @Nullable PlayerPresence findPresence(@NotNull LinkPlayer player) {
        return this.mergePresence(IdentityKey.of(player.getKey()), this.client.getEpochMillis());
    }

    private @Nullable PlayerPresence mergePresence(@NotNull IdentityKey player, long nowMillis) {
        boolean own = player.equals(this.client.getKey());
        List<PlayerPresence> devices = new ArrayList<>();

        if (own) {
            devices.add(this.createOwnPresence(1));
        }

        for (PresenceRecord record : this.collectPresences(player, nowMillis)) {
            if (!own || record.getConnection() != this.client.getConnection()) {
                devices.add(this.toPlayerPresence(record));
            }
        }

        if (devices.isEmpty()) {
            return null;
        }

        PlayerPresence shown = devices.getFirst();

        for (PlayerPresence device : devices) {
            if (ShownState.of(device).compareTo(ShownState.of(shown)) > 0) {
                shown = device;
            }
        }

        return new PlayerPresence(shown.getPlayer(), shown.getName(), shown.getModId(), shown.getModVersion(), shown.canPlayTogether(),
                                  shown.getStatus(), shown.getAwayText(), shown.getChannels(), shown.getLatencyEstimate(), devices.size());
    }

    private @NotNull PlayerPresence toPlayerPresence(@NotNull PresenceRecord record) {
        PresenceContent content = record.getContent();
        boolean playTogether = Arrays.equals(content.getIdentityDigest(), this.presence.getIdentityDigest());

        return new PlayerPresence(LinkPlayer.of(record.getAuthor().getBytes()), content.getDisplayName(), content.getModId(), content.getModVersion(),
                                  playTogether, OwnPresence.toPlayerStatus(content.getStatus()), content.getAwayText(),
                                  content.getChannels(), this.client.estimateLatency(content.findCoordinate()), 1);
    }

    /**
     * Collects the newest unexpired presence of every connection of a player over the session's topics.
     *
     * @param player    the player
     * @param nowMillis the protocol clock time
     * @return the presences, the highest sequence first
     */
    @NotNull List<@NotNull PresenceRecord> collectPresences(@NotNull IdentityKey player, long nowMillis) {
        Map<Long, PresenceRecord> newest = new HashMap<>();

        for (CommunityTopic topic : this.topics.values()) {
            for (PresenceRecord record : topic.findPresences(player, nowMillis)) {
                newest.merge(record.getConnection(), record, (first, second) -> first.getSequence() >= second.getSequence() ? first : second);
            }
        }

        List<PresenceRecord> collected = new ArrayList<>(newest.values());

        collected.sort(Comparator.comparingLong(PresenceRecord::getSequence).reversed());

        return collected;
    }

    /**
     * @return the friends: players whose presence the session follows in their player topics, in the order they were added
     */
    @Override
    public @NotNull List<@NotNull LinkPlayer> getFriends() {
        return this.contacts.getFriends();
    }

    /**
     * Checks whether the account ignores a player.
     *
     * @param player the player
     * @return {@code true} if the account ignores the player, {@code false} otherwise
     */
    @Override
    public boolean isIgnored(@NotNull LinkPlayer player) {
        return this.contacts.isIgnored(IdentityKey.of(player.getKey()));
    }

    /**
     * @return the players the account ignores, the oldest first
     */
    @Override
    public @NotNull List<@NotNull LinkPlayer> getIgnored() {
        return this.contacts.getIgnored();
    }

    /**
     * @return the friends and the ignore list of the account
     */
    @NotNull ClientContacts getContacts() {
        return this.contacts;
    }

    /**
     * Checks whether a topic is one the session takes part in now, not one it left.
     *
     * @param topic the topic
     * @return {@code true} if the session takes part in the topic, {@code false} otherwise
     */
    boolean isCurrent(@NotNull CommunityTopic topic) {
        return this.topics.get(topic.getTopic()) == topic;
    }

    /**
     * Lists the members of a channel: every player with an unexpired presence of a connection in the channel's topic, once, merged over the
     * player's connections ({@link #findPresence}); this session's player first ({@link #getSelf()}), then by name.
     *
     * @param topic the channel's topic
     * @return the members
     */
    @NotNull List<@NotNull PlayerPresence> listMembers(@NotNull CommunityTopic topic) {
        long nowMillis = this.client.getEpochMillis();
        Set<IdentityKey> players = new LinkedHashSet<>();
        List<PlayerPresence> members = new ArrayList<>();
        boolean self = false;

        for (PresenceRecord record : topic.getPresences(nowMillis)) {
            if (record.getAuthor().equals(this.client.getKey())) {
                self = true;
            } else {
                players.add(record.getAuthor());
            }
        }

        for (IdentityKey player : players) {
            PlayerPresence merged = this.mergePresence(player, nowMillis);

            if (merged != null) {
                members.add(merged);
            }
        }

        members.sort(MEMBER_ORDER);

        if (self) {
            members.addFirst(this.getSelf());
        }

        return members;
    }

    /**
     * Lists the lines of a channel without the lines of ignored players.
     *
     * @param topic the channel's topic
     * @return the lines, oldest first
     */
    @NotNull List<@NotNull ChatLine> listLines(@NotNull CommunityTopic topic) {
        List<ChatLine> lines = new ArrayList<>();

        for (ChatLineRecord line : topic.getLines()) {
            if (!this.contacts.isIgnored(line.getAuthor())) {
                lines.add(toChatLine(line));
            }
        }

        return lines;
    }


    /**
     * Takes part in a topic: the presence is signed into it with the next update.
     *
     * @param topic the topic
     */
    void addTopic(@NotNull CommunityTopic topic) {
        this.topics.put(topic.getTopic(), topic);
        this.presence.markChanged();
    }

    /**
     * Stops taking part in a topic, without a leaving presence, and forgets that it saw the topic's records: a home node hands them out again
     * when the session takes part in the topic anew.
     *
     * @param key the topic's key
     */
    void removeTopic(@NotNull TopicKey key) {
        CommunityTopic topic = this.topics.remove(key);

        if (topic == null) {
            return;
        }

        for (PresenceRecord presenceRecord : topic.getPresences(this.client.getEpochMillis())) {
            this.seen.remove(presenceRecord.getRecordId());
        }

        for (ChatLineRecord line : topic.getLines()) {
            this.seen.remove(line.getRecordId());
        }
    }

    /**
     * Joins a channel, or returns the channel the session already takes part in under that name (names that differ in case or white space
     * only are one channel).
     *
     * @param name the channel name, at most 32 UTF-8 bytes
     * @return the channel
     * @throws IllegalArgumentException if the name is empty, too long or has a control character
     * @throws IllegalStateException    if the session takes part in {@value #MAXIMUM_CHANNELS} channels
     */
    @Override
    public @NotNull ChatChannel joinChannel(@NotNull String name) {
        String cleaned = TopicKey.cleanChannelName(name);
        TopicKey key = TopicKey.ofChannel(cleaned);

        for (ClientChatChannel channel : this.channels) {
            if (channel.getTopic().getTopic().equals(key)) {
                return channel;
            }
        }

        if (this.channels.size() >= MAXIMUM_CHANNELS) {
            throw Exceptions.newIllegalStateException("The session takes part in {0} channels, the most it may.", MAXIMUM_CHANNELS);
        }

        CommunityTopic topic = new CommunityTopic(key, CommunityTopic.Role.CHANNEL, cleaned);
        ClientChatChannel channel = new ClientChatChannel(this, topic);

        this.addTopic(topic);
        this.channels.add(channel);
        LOGGER.info("BEACON.LINK: joined the channel {0}", cleaned);

        return channel;
    }

    /**
     * Leaves a channel: its topic is dropped, and the home nodes get a presence there that expires at once.
     *
     * @param channel the channel
     */
    void leaveChannel(@NotNull ClientChatChannel channel) {
        CommunityTopic topic = channel.getTopic();

        this.channels.remove(channel);
        this.queuedLines.removeIf(queued -> queued.channel == channel);
        this.presence.leave(topic);
        this.removeTopic(topic.getTopic());
        this.presence.markChanged();
        LOGGER.info("BEACON.LINK: left the channel {0}", channel.getName());
    }

    /**
     * Sets the status the session's presence shows.
     *
     * @param status the status
     */
    @Override
    public void setStatus(@NotNull PlayerStatus status) {
        this.presence.setStatus(status);
    }

    /**
     * Sets the text the session's presence shows while it is away ({@link PlayerStatus#AWAY}); the others see it in their member lists and when
     * they whisper to this player.
     *
     * @param text the away text, cut to {@value #MAXIMUM_AWAY_TEXT_LENGTH} UTF-8 bytes; empty for none
     */
    @Override
    public void setAwayText(@NotNull String text) {
        this.presence.setAwayText(text);
    }

    /**
     * Turns the session's presence off or on: an offline-appearing session publishes no presence (whispers to it then fail), while its
     * channels, rooms and games still work.
     *
     * @param offline whether the session appears offline
     */
    @Override
    public void setAppearOffline(boolean offline) {
        this.presence.setAppearOffline(offline, this.topics.values());
    }

    /**
     * Sends a whisper to a player whose presence the session holds: one copy to every live connection of the player, each sealed for that
     * connection; it is delivered when one copy is. The outcome comes to the listeners ({@link CommunityListener#onWhisperResult}).
     *
     * @param player the target
     * @param text   the text, at most {@value ChatChannel#MAXIMUM_TEXT_LENGTH} UTF-8 bytes
     * @return the sent whisper
     * @throws IllegalArgumentException if the player is this session's own, or the text is empty or too long
     */
    @Override
    public @NotNull Whisper whisper(@NotNull LinkPlayer player, @NotNull String text) {
        checkText(text);

        return this.whispers.send(player, text);
    }

    /**
     * Ignores a player: its lines and whispers are not handed out, and mods hide its rooms. The ignore list belongs to the account: every
     * session of the account shares it and follows the others' changes within seconds (a guest account's lives in memory for the run). Nothing of it
     * goes on the network.
     *
     * @param player the player
     */
    @Override
    public void ignore(@NotNull LinkPlayer player) {
        this.contacts.ignore(player);
    }

    /**
     * Stops ignoring a player, for every session of the account.
     *
     * @param player the player
     */
    @Override
    public void unignore(@NotNull LinkPlayer player) {
        this.contacts.unignore(player);
    }

    /**
     * Signs the account out everywhere else: signs a sign-out naming this connection into the account's own topic, dated now, which every
     * home node of the session gets (the ones that register later too); the session drops the account's other connections at once.
     */
    void signOutOtherDevices() {
        long nowMillis = this.client.getEpochMillis();

        this.takeSignOut(this.signOuts.signOwn(nowMillis), nowMillis);
        LOGGER.info("BEACON.LINK: signing out the other devices of {0}", this.client.getParticipant());
    }

    /**
     * Adds a friend: the session follows the player's presence in its player topic. The friend list belongs to the account: every session of
     * the account shares it (a guest account's lives in memory for the run).
     *
     * @param player the player
     * @throws IllegalArgumentException if the player is this session's own
     * @throws IllegalStateException    if the session has {@value #MAXIMUM_FRIENDS} friends
     */
    @Override
    public void addFriend(@NotNull LinkPlayer player) {
        this.contacts.addFriend(player);
    }

    /**
     * Removes a friend.
     *
     * @param player the player
     */
    @Override
    public void removeFriend(@NotNull LinkPlayer player) {
        this.contacts.removeFriend(player);
    }

    /**
     * Adds a listener; it is called on the session's thread.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull CommunityListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener
     */
    @Override
    public void removeListener(@NotNull CommunityListener listener) {
        this.listeners.remove(listener);
    }

    /**
     * Sends a line in a channel, or queues it when the chat rate holds it back.
     *
     * @param channel the channel
     * @param text    the text
     * @param emote   whether the line is an emote
     * @return {@code true} if the line is sent or queued, {@code false} otherwise (the queue is full)
     * @throws IllegalArgumentException if the text is empty or too long
     * @throws IllegalStateException    if the session left the channel
     */
    boolean sendLine(@NotNull ClientChatChannel channel, @NotNull String text, boolean emote) {
        checkText(text);

        if (!channel.isJoined()) {
            throw Exceptions.newIllegalStateException("The session left the channel {0}.", channel.getName());
        }

        long nowMillis = this.client.getEpochMillis();

        if (this.queuedLines.isEmpty() && this.chatLimits.tryAcquire(this.client.getKey(), nowMillis)) {
            this.publishLine(channel, text, emote, nowMillis);

            return true;
        }

        if (this.queuedLines.size() >= MAXIMUM_QUEUED_LINES) {
            return false;
        }

        this.queuedLines.addLast(new QueuedLine(channel, text, emote));

        return true;
    }

    private void publishLine(@NotNull ClientChatChannel channel, @NotNull String text, boolean emote, long nowMillis) {
        CommunityTopic topic = channel.getTopic();
        ChatLineRecord line = ChatLineRecord.sign(this.client.getKeyPair(), this.stamp, topic.getTopic(), this.lineSequence, nowMillis, emote, text);

        this.lineSequence = (this.lineSequence + 1L) & ChatLineRecord.MAXIMUM_SEQUENCE;
        this.markSeen(line);

        if (topic.offerLine(line)) {
            this.fireLine(channel, line);
        }

        for (NodeSession node : this.client.getNodeSessions().getHomeNodes()) {
            this.topicRequests.sendLine(topic, node, line);
        }
    }

    /**
     * Carries out the due work: the queued lines the chat rate lets go, the presence (signed again when it changed or is due), the
     * subscriptions and presences at the home nodes, the whispers, and the removal of expired presences and sign-outs.
     *
     * @param nowMillis the protocol clock time
     */
    void maintain(long nowMillis) {
        this.contacts.followStored(nowMillis);

        while (!this.queuedLines.isEmpty() && this.chatLimits.tryAcquire(this.client.getKey(), nowMillis)) {
            QueuedLine queued = this.queuedLines.removeFirst();

            this.publishLine(queued.channel, queued.text, queued.emote, nowMillis);
        }

        List<NodeSession> homeNodes = this.client.getNodeSessions().getHomeNodes();
        SignOutRecord ownSignOut = this.signOuts.findOwn();

        this.presence.update(homeNodes, this.topics.values(), this.listChannelNames(), this.whispers.getPublicKey(), nowMillis);

        for (CommunityTopic topic : List.copyOf(this.topics.values())) {
            for (NodeSession node : homeNodes) {
                this.topicRequests.maintain(topic, node, ownSignOut, nowMillis);
            }

            if (topic.removeExpired(nowMillis) && topic.getRole() == CommunityTopic.Role.CHANNEL) {
                this.fireMembersChanged(topic);
            }
        }

        this.whispers.maintain(this.listeners, nowMillis);

        this.seen.values().removeIf(expiryMillis -> expiryMillis <= nowMillis);
        this.signOuts.removeExpired(nowMillis);
    }

    /**
     * Takes records a home node pushed: checks every one and keeps the new ones. A presence of a connection a known sign-out ended is dropped,
     * a sign-out drops the presences of the connections it ends, and a sign-out of the session's player that ends this connection ends the
     * session.
     *
     * @param gossip    the records
     * @param nowMillis the protocol clock time
     * @return the number of records that failed a check
     */
    int handleGossip(@NotNull GossipMessage gossip, long nowMillis) {
        CommunityTopic topic = this.topics.get(gossip.getTopic());
        int invalid = 0;

        if (topic == null) {
            return 0;
        }

        for (TopicRecord record : gossip.getRecords()) {
            // Rooms of the mod topic come with the pushes too; the client lists rooms by searching them.
            if (record.getRecordKind() == RecordKind.ROOM || this.seen.containsKey(record.getRecordId())) {
                continue;
            }

            if (!this.isValid(topic, record, nowMillis)) {
                invalid++;

                continue;
            }

            this.markSeen(record);

            switch (record) {
                case PresenceRecord presenceRecord -> {
                    if (!this.signOuts.isEnded(presenceRecord, nowMillis) && topic.offerPresence(presenceRecord) &&
                        topic.getRole() == CommunityTopic.Role.CHANNEL) {
                        this.fireMembersChanged(topic);
                    }
                }
                case ChatLineRecord line -> {
                    ClientChatChannel channel = this.findChannel(topic);

                    if (topic.offerLine(line) && channel != null) {
                        this.fireLine(channel, line);
                    }
                }
                case SignOutRecord signOutRecord -> {
                    this.takeSignOut(signOutRecord, nowMillis);

                    if (topic.getRole() == CommunityTopic.Role.OWN_PLAYER &&
                        signOutRecord.isSignedOut(this.client.getConnection(), this.client.getConnectionStartMillis())) {
                        this.client.signOut();

                        return invalid;
                    }
                }
                default -> {
                    // Rooms are skipped above.
                }
            }
        }

        return invalid;
    }

    /**
     * Takes a sign-out of a player whose topic the session follows: the newest one of the player drops the presences of the connections it
     * ends from every topic.
     *
     * @param record    the sign-out
     * @param nowMillis the protocol clock time
     */
    private void takeSignOut(@NotNull SignOutRecord record, long nowMillis) {
        if (!this.signOuts.take(record)) {
            return;
        }

        for (CommunityTopic topic : this.topics.values()) {
            if (topic.removePresences(record.getAuthor(), presenceRecord -> this.signOuts.isEnded(presenceRecord, nowMillis)) &&
                topic.getRole() == CommunityTopic.Role.CHANNEL) {
                this.fireMembersChanged(topic);
            }
        }
    }

    private boolean isValid(@NotNull CommunityTopic topic, @NotNull TopicRecord record, long nowMillis) {
        if (!record.getTopic().equals(topic.getTopic()) || record.getExpiryMillis() <= nowMillis) {
            return false;
        }

        if (topic.getTopic().getKind() == TopicKind.PLAYER && !TopicKey.ofPlayer(record.getAuthor()).equals(topic.getTopic())) {
            return false;
        }

        return switch (record) {
            case PresenceRecord presenceRecord -> presenceRecord.getStamp().isValid(this.client.getConfiguration().getStampDifficulty()) &&
                                                  record.isSignatureValid();
            case ChatLineRecord line -> topic.getTopic().getKind() == TopicKind.CHANNEL &&
                                        line.getTimestampMillis() - nowMillis <= BeaconLinkClient.REPLAY_WINDOW_MILLIS &&
                                        line.getStamp().isValid(this.client.getConfiguration().getStampDifficulty()) && record.isSignatureValid();
            case SignOutRecord signOutRecord -> topic.getTopic().getKind() == TopicKind.PLAYER && signOutRecord.isSignatureValid();
            default -> false;
        };
    }

    private void markSeen(@NotNull TopicRecord record) {
        if (this.seen.size() >= SEEN_CAPACITY) {
            Iterator<Long> eldest = this.seen.values().iterator();

            eldest.next();
            eldest.remove();
        }

        this.seen.put(record.getRecordId(), record.getExpiryMillis());
    }

    /**
     * Takes the IDs of a topic's last records a home node pushed: asks the node for the ones the client has not seen.
     *
     * @param node the home node
     * @param have the IDs
     */
    void handleIHave(@NotNull NodeSession node, @NotNull IHaveMessage have) {
        if (!this.topics.containsKey(have.getTopic())) {
            return;
        }

        List<RecordId> missing = new ArrayList<>();

        for (RecordId id : have.getIds()) {
            if (!this.seen.containsKey(id)) {
                missing.add(id);
            }
        }

        if (!missing.isEmpty()) {
            this.client.getRequests().sendOnce(node, new IWantMessage(have.getTopic(), missing), false);
        }
    }

    /**
     * Takes a whisper a home node relayed: opens it with the whisper key of this connection's presence and hands it to the listeners unless the
     * sender is ignored or the whisper was seen before.
     *
     * @param sender the sender's key, from the signed envelope
     * @param sealed the sealed whisper for this connection
     * @return {@code true} if the whisper was opened, {@code false} otherwise (it could not be)
     */
    boolean handleSealed(@NotNull IdentityKey sender, @NotNull SealedMessage sealed) {
        return this.whispers.handleSealed(sender, sealed, this.listeners);
    }

    /**
     * Takes a reply to a whisper sent straight to a target's home node.
     *
     * @param reply  the reply, inside the replay window
     * @param source the observed source address
     * @return {@code true} if the reply answers a whisper's request from that home node with that node's key, {@code false} otherwise
     */
    boolean handleWhisperReply(@NotNull Envelope reply, @NotNull InetSocketAddress source) {
        return this.whispers.handleWhisperReply(reply, source);
    }

    /**
     * Checks whether a reply answers a whisper's request.
     *
     * @param reply  the reply
     * @param source the observed source address
     * @return {@code true} if a whisper sent a request with the reply's number to the source address, {@code false} otherwise
     */
    boolean isWhisperReply(@NotNull Envelope reply, @NotNull InetSocketAddress source) {
        return this.whispers.isWhisperReply(reply, source);
    }

    private @Nullable ClientChatChannel findChannel(@NotNull CommunityTopic topic) {
        for (ClientChatChannel channel : this.channels) {
            if (channel.getTopic() == topic) {
                return channel;
            }
        }

        return null;
    }

    private void fireLine(@NotNull ClientChatChannel channel, @NotNull ChatLineRecord line) {
        if (this.contacts.isIgnored(line.getAuthor())) {
            return;
        }

        ChatLine chatLine = toChatLine(line);

        for (CommunityListener listener : List.copyOf(this.listeners)) {
            listener.onChatLine(channel, chatLine);
        }
    }

    private void fireMembersChanged(@NotNull CommunityTopic topic) {
        ClientChatChannel channel = this.findChannel(topic);

        if (channel != null) {
            for (CommunityListener listener : List.copyOf(this.listeners)) {
                listener.onMembersChanged(channel);
            }
        }
    }

    /**
     * Sends a presence that expires at once in every topic and forgets the topics, channels, queued lines and whispers; the session closes.
     */
    void close() {
        for (CommunityTopic topic : this.topics.values()) {
            this.presence.leave(topic);
        }

        this.topics.clear();
        this.channels.clear();
        this.queuedLines.clear();
        this.whispers.clear();
    }
}

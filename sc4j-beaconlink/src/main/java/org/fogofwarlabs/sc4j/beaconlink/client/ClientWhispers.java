package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunityListener;
import org.fogofwarlabs.sc4j.beaconlink.api.community.Whisper;
import org.fogofwarlabs.sc4j.beaconlink.api.community.WhisperResult;
import org.fogofwarlabs.sc4j.beaconlink.channel.EphemeralKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.channel.WhisperSealUtils;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.ChatLineRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.community.PresenceRecord;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.*;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireReader;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireWriter;
import org.jetbrains.annotations.NotNull;

import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Sends and takes the whispers of a client's community part. A whisper goes as one copy to every live connection of the target, each sealed
 * for that connection's whisper key and sent to that connection's home peers from its presence (it never passes the client's own nodes); it is
 * delivered when one copy is. A whisper for this connection comes sealed for the whisper key its presence names, relayed by a home node; it
 * is handed to the listeners once, unless its sender is ignored.
 */
final class ClientWhispers {
    private static final int MAXIMUM_WHISPERS = 16;
    private static final int WHISPER_SEEN_CAPACITY = 256;


    private final @NotNull BeaconLinkClient client;
    private final @NotNull ClientCommunity community;
    private final @NotNull SecureRandom keyRandom;

    private final @NotNull EphemeralKeyPair whisperKeys;

    private final @NotNull List<@NotNull ClientWhisper> whispers;

    private final @NotNull LinkedHashMap<@NotNull String, @NotNull Long> seenWhispers;

    /**
     * Creates a {@link ClientWhispers} instance with a new whisper key pair of this connection.
     *
     * @param client    the client
     * @param community the community part whose presences name the targets' connections and whose listeners get the whispers
     * @param keyRandom the source of the whisper keys and the seals
     */
    ClientWhispers(@NotNull BeaconLinkClient client, @NotNull ClientCommunity community, @NotNull SecureRandom keyRandom) {
        this.client    = client;
        this.community = community;
        this.keyRandom = keyRandom;

        this.whisperKeys = EphemeralKeyPair.generate(keyRandom);

        this.whispers = new ArrayList<>();

        this.seenWhispers = new LinkedHashMap<>();
    }

    /**
     * @return the public whisper key of this connection, which its presence names
     */
    byte @NotNull [] getPublicKey() {
        return this.whisperKeys.getPublicKey();
    }

    /**
     * Checks whether a reply answers a whisper's request.
     *
     * @param reply  the reply
     * @param source the observed source address
     * @return {@code true} if a whisper sent a request with the reply's number to the source address, {@code false} otherwise
     */
    boolean isWhisperReply(@NotNull Envelope reply, @NotNull InetSocketAddress source) {
        for (ClientWhisper whisper : this.whispers) {
            NodeEndpoint homePeer = whisper.findRequest(reply.getRequestNumber());

            if (homePeer != null && homePeer.getAddress().equals(source)) {
                return true;
            }
        }

        return false;
    }


    /**
     * Sends a whisper to a player whose presence the session holds: one copy to every live connection of the player, each sealed for that
     * connection.
     *
     * @param player the target
     * @param text   the text, checked by the caller
     * @return the sent whisper
     * @throws IllegalArgumentException if the player is this session's own
     */
    @NotNull Whisper send(@NotNull LinkPlayer player, @NotNull String text) {
        IdentityKey target = IdentityKey.of(player.getKey());
        long nowMillis = this.client.getEpochMillis();

        if (target.equals(this.client.getKey())) {
            throw Exceptions.newIllegalArgumentException("The session cannot whisper to itself.");
        }

        List<PresenceRecord> connections = this.community.collectPresences(target, nowMillis);
        String name = connections.isEmpty() ? "" : connections.getFirst().getContent().getDisplayName();
        Whisper whisper = new Whisper(player, name, false, text, nowMillis);
        WireWriter plaintext = new WireWriter(Long.BYTES + 1 + ChatLineRecord.MAXIMUM_TEXT_LENGTH);
        List<ClientWhisper.Copy> copies = new ArrayList<>(connections.size());

        plaintext.writeInt64(nowMillis);
        plaintext.writeText(text, ChatLineRecord.MAXIMUM_TEXT_LENGTH);

        for (PresenceRecord presence : connections) {
            SealedMessage sealed = WhisperSealUtils.seal(this.keyRandom, this.client.getKey(), target, presence.getConnection(),
                                                         presence.getContent().getWhisperKey(), plaintext.toByteArray());

            if (sealed != null) {
                copies.add(new ClientWhisper.Copy(sealed, presence.getContent().getHomePeers()));
            }
        }

        if (this.whispers.size() >= MAXIMUM_WHISPERS) {
            this.whispers.removeFirst();
        }

        this.whispers.add(new ClientWhisper(whisper, copies, this.client.getConfiguration().getRequestAttempts(), nowMillis));

        return whisper;
    }

    /**
     * Sends the due copies of the whispers, hands the outcome of a finished whisper to the listeners and drops the finished whispers.
     *
     * @param listeners the community part's listeners
     * @param nowMillis the protocol clock time
     */
    void maintain(@NotNull List<@NotNull CommunityListener> listeners, long nowMillis) {
        for (ClientWhisper whisper : List.copyOf(this.whispers)) {
            whisper.maintain(this.client, nowMillis);

            WhisperResult result = whisper.takeResult();

            if (result != null) {
                for (CommunityListener listener : List.copyOf(listeners)) {
                    listener.onWhisperResult(whisper.getWhisper(), result);
                }
            }
        }

        this.whispers.removeIf(ClientWhisper::isFinished);
    }

    /**
     * Takes a whisper a home node relayed: opens it with the whisper key of this connection's presence and hands it to the listeners unless the
     * sender is ignored or the whisper was seen before.
     *
     * @param sender    the sender's key, from the signed envelope
     * @param sealed    the sealed whisper for this connection
     * @param listeners the community part's listeners
     * @return {@code true} if the whisper was opened, {@code false} otherwise (it could not be)
     */
    boolean handleSealed(@NotNull IdentityKey sender, @NotNull SealedMessage sealed, @NotNull List<@NotNull CommunityListener> listeners) {
        byte[] plaintext = sealed.getTargetConnection() == this.client.getConnection()
                           ? WhisperSealUtils.open(this.whisperKeys, sender, this.client.getKey(), sealed)
                           : null;

        if (plaintext == null) {
            return false;
        }

        WireReader reader = new WireReader(plaintext, 0, plaintext.length);
        long timestampMillis = reader.readInt64();
        String text = reader.readText(ChatLineRecord.MAXIMUM_TEXT_LENGTH);

        if (!reader.isComplete() || text.isEmpty()) {
            return false;
        }

        String seenKey = sender + "/" + HexFormat.of().formatHex(sealed.getEphemeralKey());

        if (this.seenWhispers.containsKey(seenKey)) {
            return true;
        }

        if (this.seenWhispers.size() >= WHISPER_SEEN_CAPACITY) {
            this.seenWhispers.remove(this.seenWhispers.keySet().iterator().next());
        }

        this.seenWhispers.put(seenKey, timestampMillis);

        if (this.community.getContacts().isIgnored(sender)) {
            return true;
        }

        List<PresenceRecord> connections = this.community.collectPresences(sender, this.client.getEpochMillis());
        String name = connections.isEmpty() ? "" : connections.getFirst().getContent().getDisplayName();
        Whisper whisper = new Whisper(LinkPlayer.of(sender.getBytes()), name, true, text, timestampMillis);

        for (CommunityListener listener : List.copyOf(listeners)) {
            listener.onWhisper(whisper);
        }

        return true;
    }

    /**
     * Takes a reply to a whisper sent straight to a target's home peer.
     *
     * @param reply  the reply, inside the replay window
     * @param source the observed source address
     * @return {@code true} if the reply answers a whisper's request from that home peer with that peer's key, {@code false} otherwise
     */
    boolean handleWhisperReply(@NotNull Envelope reply, @NotNull InetSocketAddress source) {
        for (ClientWhisper whisper : this.whispers) {
            NodeEndpoint homePeer = whisper.findRequest(reply.getRequestNumber());

            if (homePeer != null && homePeer.getAddress().equals(source) && homePeer.getKey().equals(reply.getSender()) &&
                reply.getBody() instanceof ResultMessage result && reply.isSignatureValid()) {
                whisper.handleAnswer(reply.getRequestNumber(), result.getStatus() == ResultStatus.DELIVERED);

                return true;
            }
        }

        return false;
    }

    /**
     * Forgets the whispers that wait for an answer.
     */
    void clear() {
        this.whispers.clear();
    }
}

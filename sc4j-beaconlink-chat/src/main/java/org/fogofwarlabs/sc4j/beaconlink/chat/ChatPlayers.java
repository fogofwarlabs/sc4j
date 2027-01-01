package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerPresence;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Names and finds the players a {@link ChannelChat} sees: a player's tagged name from the presence the session holds or the last one the chat
 * saw, a player by tagged name or by name, a channel's members in the member list's order, and a player's mod and status texts.
 */
final class ChatPlayers {
    private final @NotNull CommunitySession community;
    private final @NotNull ChatLanguage language;

    /**
     * The last tagged name seen of each player, for the friends whose presence the session does not hold.
     */
    private final @NotNull Map<@NotNull LinkPlayer, @NotNull String> knownNames;

    /**
     * Creates a {@link ChatPlayers} instance.
     *
     * @param community the community session
     * @param language  the language of the texts
     */
    ChatPlayers(@NotNull CommunitySession community, @NotNull ChatLanguage language) {
        this.community = community;
        this.language  = language;

        this.knownNames = new HashMap<>();
    }

    /**
     * Returns a player's tagged name: from the presence the session holds, else the last one the chat saw, else an unknown name with the
     * player's tag.
     *
     * @param player the player
     * @return the tagged name
     */
    @NotNull String getTaggedName(@NotNull LinkPlayer player) {
        PlayerPresence presence = this.community.findPresence(player);

        if (presence != null) {
            return presence.getTaggedName();
        }

        String known = this.knownNames.get(player);

        return known != null ? known : player.formatTaggedName(CommunityText.UNKNOWN.get(this.getLocale()));
    }

    /**
     * Keeps the tagged name the chat saw of a player.
     *
     * @param player     the player
     * @param taggedName the player's tagged name
     */
    void rememberName(@NotNull LinkPlayer player, @NotNull String taggedName) {
        this.knownNames.put(player, taggedName);
    }

    /**
     * @param member a member
     * @return {@code true} if the member is this player, {@code false} otherwise
     */
    boolean isSelf(@NotNull PlayerPresence member) {
        return this.community.getSelf().getPlayer().equals(member.getPlayer());
    }

    /**
     * Finds a player the session sees: a member of a joined channel or a friend, by tagged name ({@code Name#tag}, case ignored), or by name
     * alone when one player has it.
     *
     * @param name the tagged name or the name
     * @return the player's presence, or {@code null} if none or several match
     */
    @Nullable PlayerPresence findPlayer(@NotNull String name) {
        List<PlayerPresence> known = new ArrayList<>();

        known.add(this.community.getSelf());

        for (ChatChannel joined : this.community.getChannels()) {
            known.addAll(joined.getMembers());
        }

        for (LinkPlayer friend : this.community.getFriends()) {
            PlayerPresence presence = this.community.findPresence(friend);

            if (presence != null) {
                known.add(presence);
            }
        }

        boolean tagged = name.indexOf(LinkPlayer.TAG_SEPARATOR) >= 0;
        PlayerPresence found = null;

        for (PlayerPresence presence : known) {
            String candidate = tagged ? presence.getTaggedName() : presence.getName();

            if (!candidate.equalsIgnoreCase(name) || found != null && found.getPlayer().equals(presence.getPlayer())) {
                continue;
            }

            if (found != null) {
                return null;
            }

            found = presence;
        }

        return found;
    }

    /**
     * Returns a channel's members in the member list's order: this player first, then friends, then players of this mod who can play with this
     * player, then the others, each group by tagged name.
     *
     * @param chatChannel the channel
     * @return the members
     */
    @NotNull List<@NotNull PlayerPresence> sortMembers(@NotNull ChatChannel chatChannel) {
        LinkPlayer self = this.community.getSelf().getPlayer();
        List<LinkPlayer> friends = this.community.getFriends();
        String modId = this.community.getSelf().getModId();
        List<PlayerPresence> sorted = new ArrayList<>(chatChannel.getMembers());

        sorted.sort(Comparator.<PlayerPresence>comparingInt(member -> member.getPlayer().equals(self) ? 0 : 1)
                              .thenComparingInt(member -> friends.contains(member.getPlayer()) ? 0 : 1)
                              .thenComparingInt(member -> member.getModId().equals(modId) && member.canPlayTogether() ? 0 : 1)
                              .thenComparing(member -> member.getTaggedName().toLowerCase(Locale.ROOT)));

        return sorted;
    }

    /**
     * Returns a player's mod as the member list shows it: the mod id and version, with the mark of another version.
     *
     * @param player the player
     * @return the mod text
     */
    @NotNull String describeMod(@NotNull PlayerPresence player) {
        String mod = player.getModId() + ChannelChat.WORD_SEPARATOR + player.getModVersion();

        return player.canPlayTogether() ? mod : mod + ChannelChat.LIST_SEPARATOR + CommunityText.OTHER_VERSION.get(this.getLocale());
    }

    /**
     * Returns a player's status text, with the channels of a player in channels.
     *
     * @param player the player
     * @return the status text
     */
    @NotNull String describeStatus(@NotNull PlayerPresence player) {
        String status = this.getStatusText(player);
        List<String> channelNames = player.getChannels();

        return channelNames.isEmpty() ? status : status + ChannelChat.LIST_SEPARATOR + String.join(ChannelChat.LIST_SEPARATOR, channelNames);
    }

    /**
     * Returns a player's status word.
     *
     * @param player the player's presence, or {@code null} for a player who is offline
     * @return the status word
     */
    @NotNull String getStatusText(@Nullable PlayerPresence player) {
        if (player == null) {
            return CommunityText.STATUS_OFFLINE.get(this.getLocale());
        }

        return switch (player.getStatus()) {
            case AVAILABLE -> CommunityText.STATUS_AVAILABLE.get(this.getLocale());
            case AWAY -> player.getAwayText().isEmpty() ? CommunityText.STATUS_AWAY.get(this.getLocale())
                                                        : CommunityText.STATUS_AWAY_TEXT.format(this.getLocale(), player.getAwayText());
            case IN_ROOM -> CommunityText.STATUS_IN_ROOM.get(this.getLocale());
            case IN_GAME -> CommunityText.STATUS_IN_GAME.get(this.getLocale());
        };
    }

    private @NotNull Locale getLocale() {
        return this.language.getLocale();
    }
}

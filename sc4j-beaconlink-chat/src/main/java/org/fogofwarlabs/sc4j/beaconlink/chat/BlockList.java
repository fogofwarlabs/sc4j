package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerPresence;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manages the blocked players of a {@link ChannelChat} on the community session's ignore list, which the account's sessions share: blocking
 * and unblocking with its log notice, the {@code /ignore} and {@code /unignore} commands, and leaving the rooms of blocked players out of a
 * room list.
 */
final class BlockList {
    private final @NotNull CommunitySession community;
    private final @NotNull ChatLanguage language;

    private final @NotNull ChatPlayers players;
    private final @NotNull ChatWhispers whispers;
    private final @NotNull ChatHistory history;

    /**
     * Creates a {@link BlockList} instance.
     *
     * @param community the community session, whose ignore list holds the blocked players
     * @param language  the language of the texts
     * @param players   the players of the chat
     * @param whispers  the whispers of the chat, whose target a blocked player stops being
     * @param history   the log of the chat
     */
    BlockList(@NotNull CommunitySession community, @NotNull ChatLanguage language,
              @NotNull ChatPlayers players, @NotNull ChatWhispers whispers, @NotNull ChatHistory history) {
        this.community = community;
        this.language  = language;

        this.players  = players;
        this.whispers = whispers;
        this.history  = history;
    }

    /**
     * @param player a player
     * @return {@code true} if the account blocks (ignores) the player, {@code false} otherwise
     */
    boolean isBlocked(@NotNull LinkPlayer player) {
        return this.community.isIgnored(player);
    }


    /**
     * Blocks a player in every session of the account; the player stops being the whisper target.
     *
     * @param player the player; this player is never blocked
     */
    void block(@NotNull LinkPlayer player) {
        if (player.equals(this.community.getSelf().getPlayer())) {
            return;
        }

        if (player.equals(this.whispers.findTarget())) {
            this.whispers.setTarget(null);
        }

        this.community.ignore(player);
        this.history.addInfo(CommunityText.BLOCKED.format(this.getLocale(), this.players.getTaggedName(player)));
    }

    /**
     * Stops blocking a player, in every session of the account.
     *
     * @param player the player
     */
    void unblock(@NotNull LinkPlayer player) {
        this.community.unignore(player);
        this.history.addInfo(CommunityText.UNBLOCKED.format(this.getLocale(), this.players.getTaggedName(player)));
    }

    /**
     * Runs {@code /ignore} or {@code /unignore}: ignores or stops ignoring the named player; an ignored player stops being the whisper
     * target.
     *
     * @param name    the typed text after the command
     * @param ignored {@code true} to ignore the player, {@code false} to stop ignoring
     */
    void setIgnored(@NotNull String name, boolean ignored) {
        if (name.isEmpty()) {
            CommunityText usage = ignored ? CommunityText.HELP_IGNORE : CommunityText.HELP_UNIGNORE;

            this.history.addError(CommunityText.USAGE.format(this.getLocale(), usage.get(this.getLocale())));

            return;
        }

        PlayerPresence player = this.players.findPlayer(name);

        if (player == null || this.players.isSelf(player)) {
            this.history.addError(CommunityText.UNKNOWN_PLAYER.format(this.getLocale(), name));

            return;
        }

        if (ignored) {
            if (player.getPlayer().equals(this.whispers.findTarget())) {
                this.whispers.setTarget(null);
            }

            this.community.ignore(player.getPlayer());
        } else {
            this.community.unignore(player.getPlayer());
        }

        this.history.addInfo((ignored ? CommunityText.IGNORED : CommunityText.UNIGNORED).format(this.getLocale(), player.getTaggedName()));
    }

    /**
     * Filters out the rooms of blocked players.
     *
     * @param rooms the found rooms
     * @return the rooms whose host is not blocked, in their order
     */
    @NotNull List<@NotNull FoundRoom<LinkParticipant>> listUnblockedRooms(@NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms) {
        List<FoundRoom<LinkParticipant>> unblocked = new ArrayList<>(rooms.size());

        for (FoundRoom<LinkParticipant> room : rooms) {
            if (!this.community.isIgnored(room.getHost().getPlayer())) {
                unblocked.add(room);
            }
        }

        return unblocked;
    }

    private @NotNull Locale getLocale() {
        return this.language.getLocale();
    }
}

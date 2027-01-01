package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Runs the whispers of a {@link ChannelChat}: the player the input whispers to, the sender of the last incoming whisper for {@code /r}, the
 * {@code /w} and {@code /r} commands, and the log entries of incoming whispers and of the outcome of sent ones.
 */
final class ChatWhispers {
    private final @NotNull CommunitySession community;
    private final @NotNull ChatLanguage language;

    private final @NotNull ChatPlayers players;
    private final @NotNull ChatHistory history;

    /**
     * The player the input whispers to, or {@code null} while it says lines in the channel.
     */
    private @Nullable LinkPlayer target;
    /**
     * The player of the last incoming whisper, for {@code /r}.
     */
    private @Nullable LinkPlayer replyTarget;

    /**
     * Creates a {@link ChatWhispers} instance without a target.
     *
     * @param community the community session
     * @param language  the language of the texts
     * @param players   the players of the chat
     * @param history   the log of the chat
     */
    ChatWhispers(@NotNull CommunitySession community, @NotNull ChatLanguage language, @NotNull ChatPlayers players, @NotNull ChatHistory history) {
        this.community = community;
        this.language  = language;

        this.players = players;
        this.history = history;

        this.target      = null;
        this.replyTarget = null;
    }

    /**
     * @return the player the input whispers to, or {@code null} while it says lines in the channel
     */
    @Nullable LinkPlayer findTarget() {
        return this.target;
    }

    /**
     * Sets the player the input whispers to.
     *
     * @param player the player, or {@code null} to say lines in the channel again
     */
    void setTarget(@Nullable LinkPlayer player) {
        this.target = player;
    }


    /**
     * Returns the start of a whisper to a player, as the input takes it.
     *
     * @param player the player
     * @return the whisper command with the player's tagged name and a space
     */
    @NotNull String createStart(@NotNull LinkPlayer player) {
        String command = ChatCommand.WHISPER.getNames().getFirst();

        return command + ChannelChat.WORD_SEPARATOR + this.players.getTaggedName(player) + ChannelChat.WORD_SEPARATOR;
    }

    /**
     * Takes a typed whisper start out of the input's text: a whisper command, the name of a player the chat finds and a space make that
     * player the target.
     *
     * @param typed the input's text
     * @return the text after the whisper start, or the text unchanged if it does not start with one
     */
    @NotNull String takeStart(@NotNull String typed) {
        int commandEnd = typed.indexOf(' ');

        if (commandEnd < 0 || ChatCommand.find(typed) != ChatCommand.WHISPER) {
            return typed;
        }

        int nameEnd = typed.indexOf(' ', commandEnd + 1);

        if (nameEnd <= commandEnd + 1) {
            return typed;
        }

        PlayerPresence found = this.players.findPlayer(typed.substring(commandEnd + 1, nameEnd));

        if (found == null || this.players.isSelf(found)) {
            return typed;
        }

        this.target = found.getPlayer();

        return typed.substring(nameEnd + 1);
    }

    /**
     * Runs {@code /w}: whispers the text after the player's name to that player.
     *
     * @param arguments the typed text after the command
     */
    void whisper(@NotNull String arguments) {
        int space = arguments.indexOf(' ');
        String text = space < 0 ? "" : arguments.substring(space + 1).strip();

        if (text.isEmpty()) {
            this.history.addError(CommunityText.USAGE.format(this.getLocale(), CommunityText.HELP_WHISPER.get(this.getLocale())));

            return;
        }

        String name = arguments.substring(0, space);
        PlayerPresence found = this.players.findPlayer(name);

        if (found == null) {
            this.history.addError(CommunityText.UNKNOWN_PLAYER.format(this.getLocale(), name));

            return;
        }

        this.send(found.getPlayer(), text);
    }

    /**
     * Runs {@code /r}: whispers the text to the player of the last incoming whisper.
     *
     * @param text the typed text after the command
     */
    void reply(@NotNull String text) {
        LinkPlayer replied = this.replyTarget;

        if (replied == null) {
            this.history.addError(CommunityText.NO_REPLY.get(this.getLocale()));

            return;
        }

        if (text.isEmpty()) {
            this.history.addError(CommunityText.USAGE.format(this.getLocale(), CommunityText.HELP_REPLY.get(this.getLocale())));

            return;
        }

        this.send(replied, text);
    }

    /**
     * Sends a whisper; this player and a text that is too long are logged as errors. The sent whisper shows once its outcome is known
     * ({@link #onWhisperResult}).
     *
     * @param receiver the player
     * @param text     the text
     */
    void send(@NotNull LinkPlayer receiver, @NotNull String text) {
        if (receiver.equals(this.community.getSelf().getPlayer())) {
            this.history.addError(CommunityText.UNKNOWN_PLAYER.format(this.getLocale(), this.community.getSelf().getTaggedName()));

            return;
        }

        if (ChannelChat.isTextTooLong(text)) {
            this.history.addError(CommunityText.TOO_LONG.get(this.getLocale()));

            return;
        }

        this.community.whisper(receiver, text);
    }


    /**
     * Logs an incoming whisper and makes its sender the target of {@code /r}; a blocked player's whisper is hidden.
     *
     * @param whisper the whisper
     */
    void onWhisper(@NotNull Whisper whisper) {
        if (this.community.isIgnored(whisper.getOther())) {
            return;
        }

        this.replyTarget = whisper.getOther();
        this.players.rememberName(whisper.getOther(), whisper.getTaggedOtherName());

        String prefix = CommunityText.WHISPER_FROM.format(this.getLocale(), whisper.getTaggedOtherName());

        this.history.add(ChatEntry.createWhisper(prefix, whisper.getText(), whisper.getOther(), whisper.getTaggedOtherName(), false));
    }

    /**
     * Logs a delivered whisper, followed by the target's away notice while the target shows away, or an error if the target is offline. The
     * away notice names no player; it and the offline error belong to the current channel.
     *
     * @param whisper the sent whisper
     * @param result  the outcome
     */
    void onWhisperResult(@NotNull Whisper whisper, @NotNull WhisperResult result) {
        String name = whisper.getTaggedOtherName();

        if (result != WhisperResult.DELIVERED) {
            this.history.addError(CommunityText.NOT_ONLINE.format(this.getLocale(), name), whisper.getOther(), name);

            return;
        }

        String prefix = CommunityText.WHISPER_TO.format(this.getLocale(), name);
        PlayerPresence receiver = this.community.findPresence(whisper.getOther());

        this.history.add(ChatEntry.createWhisper(prefix, whisper.getText(), whisper.getOther(), name, true));

        if (receiver != null && receiver.getStatus() == PlayerStatus.AWAY) {
            this.history.addInfo(receiver.getAwayText().isEmpty() ? CommunityText.IS_AWAY.format(this.getLocale(), name)
                                                                  : CommunityText.IS_AWAY_TEXT.format(this.getLocale(), name, receiver.getAwayText()));
        }
    }

    private @NotNull Locale getLocale() {
        return this.language.getLocale();
    }
}

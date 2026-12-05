package org.fogofwarlabs.sc4j.launcher.session;

import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunityListener;
import org.fogofwarlabs.sc4j.beaconlink.api.community.Whisper;
import org.fogofwarlabs.sc4j.beaconlink.api.community.WhisperResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Records the whispers of a launcher session once, from the community's whisper events: those the account sends, with their outcome, and
 * those it receives. A whisper the chat sent ({@code /w}, {@code /r}) shows from its outcome on. The oldest give way after
 * {@value #MAXIMUM_WHISPERS}. Used on the session's thread only.
 */
final class WhisperLog implements CommunityListener {
    private static final int MAXIMUM_WHISPERS = 100;

    /**
     * Holds a whisper the session shows while the session thread may still change its state.
     */
    private static final class WhisperEntry {
        private final @NotNull FriendCode otherCode;
        private final @NotNull String otherTaggedName;

        private final @NotNull String text;
        private final long timestampMillis;

        private final @Nullable Whisper sent;

        private @NotNull WhisperState state;

        private WhisperEntry(@NotNull FriendCode otherCode, @NotNull String otherTaggedName, @NotNull String text, long timestampMillis,
                             @Nullable Whisper sent, @NotNull WhisperState state) {
            this.otherCode       = otherCode;
            this.otherTaggedName = otherTaggedName;

            this.text            = text;
            this.timestampMillis = timestampMillis;

            this.sent = sent;

            this.state = state;
        }

        private @NotNull WhisperView createView() {
            return new WhisperView(this.otherCode, this.otherTaggedName, this.text, this.timestampMillis, this.state);
        }
    }


    private final @NotNull Map<@NotNull FriendCode, @NotNull String> names;

    private final @NotNull List<@NotNull WhisperEntry> whispers;

    /**
     * Creates a {@link WhisperLog} instance.
     *
     * @param names the tagged names of the players the session saw, by friend code, which the log reads and adds to
     */
    WhisperLog(@NotNull Map<@NotNull FriendCode, @NotNull String> names) {
        this.names = names;

        this.whispers = new ArrayList<>();
    }

    /**
     * Called when a whisper arrived; whispers of ignored players are not handed out.
     *
     * @param whisper the whisper
     */
    @Override
    public void onWhisper(@NotNull Whisper whisper) {
        FriendCode sender = FriendCode.of(whisper.getOther().getKey());

        if (!whisper.getOtherName().isEmpty()) {
            this.names.put(sender, whisper.getTaggedOtherName());
        }

        this.add(new WhisperEntry(sender, whisper.getTaggedOtherName(), whisper.getText(), whisper.getTimestampMillis(),
                                  null, WhisperState.RECEIVED));
    }

    /**
     * Called when the outcome of a sent whisper is known.
     *
     * @param whisper the sent whisper
     * @param result  the outcome
     */
    @Override
    public void onWhisperResult(@NotNull Whisper whisper, @NotNull WhisperResult result) {
        WhisperState state = result == WhisperResult.DELIVERED ? WhisperState.DELIVERED : WhisperState.NOT_DELIVERED;
        boolean recorded = false;

        for (WhisperEntry entry : this.whispers) {
            if (entry.sent == whisper) {
                entry.state = state;
                recorded    = true;
            }
        }

        // A whisper the chat sent ("/w", "/r") shows from its outcome on.
        if (!recorded) {
            FriendCode target = FriendCode.of(whisper.getOther().getKey());
            String name = this.names.getOrDefault(target, whisper.getTaggedOtherName());

            this.add(new WhisperEntry(target, name, whisper.getText(), whisper.getTimestampMillis(), whisper, state));
        }
    }

    /**
     * Records a whisper the account sent, which shows as sending until its outcome is known.
     *
     * @param player the player's friend code
     * @param text   the text
     * @param sent   the sent whisper
     */
    void addSent(@NotNull FriendCode player, @NotNull String text, @NotNull Whisper sent) {
        String name = this.names.getOrDefault(player, sent.getTaggedOtherName());

        this.add(new WhisperEntry(player, name, text, sent.getTimestampMillis(), sent, WhisperState.SENDING));
    }

    /**
     * Creates the views of the recorded whispers.
     *
     * @return the views, the oldest first
     */
    @NotNull List<@NotNull WhisperView> createViews() {
        List<WhisperView> views = new ArrayList<>(this.whispers.size());

        for (WhisperEntry entry : this.whispers) {
            views.add(entry.createView());
        }

        return views;
    }

    private void add(@NotNull WhisperEntry entry) {
        if (this.whispers.size() >= MAXIMUM_WHISPERS) {
            this.whispers.removeFirst();
        }

        this.whispers.add(entry);
    }
}

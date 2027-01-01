package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.DataKey;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the game a replay ({@link GameFileFormat#createRecording}) or a save ({@link GameFileFormat#writeSave}) is written of: the game
 * between two ticks, for a replay before its first recorded tick, the members of its session in session order, the rules of a network session,
 * the time the game is recorded or saved and the game's own start data by key ({@link DataKey}). A game without a session has no members and no
 * rules ({@link #of}). The simulation reads no clock: the app gives the time ({@link Builder#setRecordingMillis}).
 * <p>
 * A start is immutable; {@link #with} returns a copy with one more value and {@link #withRecordingMillis} a copy with another recording time.
 */
public final class GameFileStart {
    /**
     * Holds one member of a recorded game's session: its name and its player, none for an observer.
     */
    public static final class Member {
        private final @NotNull String name;
        private final @Nullable Player player;

        /**
         * Creates a {@link Member} instance.
         *
         * @param name   the name the member plays under
         * @param player the player the member plays, or {@code null} for an observer
         */
        public Member(@NotNull String name, @Nullable Player player) {
            this.name   = name;
            this.player = player;
        }

        /**
         * @return the name the member plays under
         */
        public @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the player the member plays, or {@code null} for an observer
         */
        public @Nullable Player findPlayer() {
            return this.player;
        }

        /**
         * @return {@code true} if the member plays no player, {@code false} otherwise
         */
        public boolean isObserver() {
            return this.player == null;
        }


        /**
         * @return the name and the player, for diagnostics
         */
        @Override
        public @NotNull String toString() {
            return this.name + (this.player != null ? " (" + this.player + ")" : " (observer)");
        }
    }

    /**
     * Builds {@link GameFileStart} instances.
     */
    public static final class Builder {
        private final @NotNull Game game;

        private final @NotNull List<@NotNull Member> members;
        private @Nullable SessionRules rules;
        private long recordingMillis;

        private final @NotNull Map<@NotNull DataKey<?>, @NotNull Object> data;

        /**
         * Creates a {@link Builder} instance of a game without members, rules, recording time and start data.
         *
         * @param game the game, between ticks
         */
        public Builder(@NotNull Game game) {
            this.game = game;

            this.members         = new ArrayList<>();
            this.rules           = null;
            this.recordingMillis = GameFileSummary.NO_RECORDING_TIME;

            this.data = new HashMap<>();
        }

        /**
         * Adds a member of the game's session; members are added in the session's order.
         *
         * @param name   the name the member plays under
         * @param player the player the member plays, or {@code null} for an observer
         * @return this instance for chaining
         * @throws IllegalArgumentException if the player is not a player of the game
         */
        public @NotNull Builder addMember(@NotNull String name, @Nullable Player player) {
            if (player != null && (player.getIndex() >= this.game.getPlayers().size() || this.game.getPlayer(player.getIndex()) != player)) {
                throw Exceptions.newIllegalArgumentException("The member {0} plays the player {1}, which is not a player of the game.",
                                                             name, player);
            }

            this.members.add(new Member(name, player));

            return this;
        }

        /**
         * Sets the rules of the game's network session.
         *
         * @param rules the rules, or {@code null} for a game without network session
         * @return this instance for chaining
         */
        public @NotNull Builder setRules(@Nullable SessionRules rules) {
            this.rules = rules;

            return this;
        }

        /**
         * Sets the time the game is recorded or saved, such as the wall-clock time of the first recorded tick.
         *
         * @param epochMillis the time in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME} to record none
         * @return this instance for chaining
         */
        public @NotNull Builder setRecordingMillis(long epochMillis) {
            this.recordingMillis = epochMillis;

            return this;
        }

        /**
         * Sets one value of the game's own start data; setting a key again replaces its value.
         *
         * @param <T>   the type of the value
         * @param key   the key
         * @param value the value
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is not of the key's type
         */
        public <T> @NotNull Builder set(@NotNull DataKey<T> key, @NotNull T value) {
            if (!key.getType().isInstance(value)) {
                throw Exceptions.newIllegalArgumentException("The start data {0} takes a {1}, not a {2}.",
                                                             key, key.getType().getName(), value.getClass().getName());
            }

            this.data.put(key, value);

            return this;
        }


        /**
         * Builds a {@link GameFileStart} instance.
         *
         * @return the built {@link GameFileStart} instance
         */
        public @NotNull GameFileStart build() {
            return new GameFileStart(this.game, List.copyOf(this.members), this.rules, this.recordingMillis, Map.copyOf(this.data));
        }
    }

    /**
     * Creates a {@link GameFileStart} instance of a game without session: no members, no rules, no recording time and no start data.
     *
     * @param game the game, between ticks
     * @return the created {@link GameFileStart} instance
     */
    public static @NotNull GameFileStart of(@NotNull Game game) {
        return new Builder(game).build();
    }


    private final @NotNull Game game;

    private final @NotNull List<@NotNull Member> members;
    private final @Nullable SessionRules rules;
    private final long recordingMillis;

    private final @NotNull Map<@NotNull DataKey<?>, @NotNull Object> data;

    private GameFileStart(@NotNull Game game,
                          @NotNull List<@NotNull Member> members, @Nullable SessionRules rules, long recordingMillis,
                          @NotNull Map<@NotNull DataKey<?>, @NotNull Object> data) {
        this.game = game;

        this.members         = members;
        this.rules           = rules;
        this.recordingMillis = recordingMillis;

        this.data = data;
    }

    /**
     * @return the game, between ticks
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the members of the game's session in the session's order, none for a game without session
     */
    public @NotNull List<@NotNull Member> getMembers() {
        return this.members;
    }

    /**
     * @return the rules of the game's network session, or {@code null} for a game without network session
     */
    public @Nullable SessionRules findRules() {
        return this.rules;
    }

    /**
     * @return the time the game is recorded or saved in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME} if the start
     *         holds none
     */
    public long getRecordingMillis() {
        return this.recordingMillis;
    }


    /**
     * Finds the first member that plays a player.
     *
     * @param player the player
     * @return the member, or {@code null} if no member plays the player
     */
    public @Nullable Member findMember(@NotNull Player player) {
        for (Member member : this.members) {
            if (member.findPlayer() == player) {
                return member;
            }
        }

        return null;
    }

    /**
     * Finds one value of the game's own start data.
     *
     * @param <T> the type of the value
     * @param key the key
     * @return the value, or {@code null} if the start has none of the key
     */
    public <T> @Nullable T find(@NotNull DataKey<T> key) {
        Object value = this.data.get(key);

        return value != null ? key.getType().cast(value) : null;
    }

    /**
     * Returns one value of the game's own start data.
     *
     * @param <T> the type of the value
     * @param key the key
     * @return the value
     * @throws IllegalArgumentException if the start has no value of the key
     */
    public <T> @NotNull T get(@NotNull DataKey<T> key) {
        T value = this.find(key);

        if (value == null) {
            throw Exceptions.newIllegalArgumentException("The start of the game has no {0}.", key);
        }

        return value;
    }

    /**
     * Returns a copy of this start with one more value of the game's own start data; a value of the key is replaced.
     *
     * @param <T>   the type of the value
     * @param key   the key
     * @param value the value
     * @return the copy
     * @throws IllegalArgumentException if the value is not of the key's type
     */
    public <T> @NotNull GameFileStart with(@NotNull DataKey<T> key, @NotNull T value) {
        return this.copy().set(key, value).build();
    }

    /**
     * Returns a copy of this start with another time the game is recorded or saved.
     *
     * @param epochMillis the time in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME} to record none
     * @return the copy
     */
    public @NotNull GameFileStart withRecordingMillis(long epochMillis) {
        return this.copy().setRecordingMillis(epochMillis).build();
    }

    private @NotNull Builder copy() {
        Builder copy = new Builder(this.game).setRules(this.rules).setRecordingMillis(this.recordingMillis);

        for (Member member : this.members) {
            copy.addMember(member.getName(), member.findPlayer());
        }

        copy.data.putAll(this.data);

        return copy;
    }
}

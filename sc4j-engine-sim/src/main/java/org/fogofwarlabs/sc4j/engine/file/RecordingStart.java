package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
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
 * Holds the start of a game a replay format records ({@link GameFileFormat#createRecording}): the game, between ticks before its first recorded
 * tick, with its setup (the map, the player slots, the seed and the options, {@link Game#getSetup()}) and its players; the members of its
 * session in their order, each with the name it plays under and the player it plays, none for an observer; the rules of a network session; and
 * the game's own start data by key ({@link StartDataKey}), such as the records of a lobby. A format whose file header needs this data writes it
 * from the start. A game without a session has no members and no rules ({@link #of}).
 * <p>
 * A start is immutable; {@link #with} returns a copy with one more value, so that a mod adds its own data to a start the engine creates, such as
 * the start of a network game.
 */
public final class RecordingStart {
    /**
     * Holds one member of a recorded game's session: the name it plays under and the player it plays, none for an observer.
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
     * Builds {@link RecordingStart} instances.
     */
    public static final class Builder {
        private final @NotNull Game game;

        private final @NotNull List<@NotNull Member> members;
        private @Nullable SessionRules rules;

        private final @NotNull Map<@NotNull StartDataKey<?>, @NotNull Object> data;

        /**
         * Creates a {@link Builder} instance of a game without members, rules and start data.
         *
         * @param game the game, between ticks before its first recorded tick
         */
        public Builder(@NotNull Game game) {
            this.game = game;

            this.members = new ArrayList<>();
            this.rules   = null;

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
         * Sets one value of the game's own start data; setting a key again replaces its value.
         *
         * @param <T>   the type of the value
         * @param key   the key
         * @param value the value
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is not of the key's type
         */
        public <T> @NotNull Builder set(@NotNull StartDataKey<T> key, @NotNull T value) {
            if (!key.getType().isInstance(value)) {
                throw Exceptions.newIllegalArgumentException("The start data {0} takes a {1}, not a {2}.",
                                                             key, key.getType().getName(), value.getClass().getName());
            }

            this.data.put(key, value);

            return this;
        }


        /**
         * Builds a {@link RecordingStart} instance.
         *
         * @return the built {@link RecordingStart} instance
         */
        public @NotNull RecordingStart build() {
            return new RecordingStart(this.game, List.copyOf(this.members), this.rules, Map.copyOf(this.data));
        }
    }

    /**
     * Creates a {@link RecordingStart} instance of a game without session: no members, no rules and no start data.
     *
     * @param game the game, between ticks before its first recorded tick
     * @return the created {@link RecordingStart} instance
     */
    public static @NotNull RecordingStart of(@NotNull Game game) {
        return new Builder(game).build();
    }


    private final @NotNull Game game;

    private final @NotNull List<@NotNull Member> members;
    private final @Nullable SessionRules rules;

    private final @NotNull Map<@NotNull StartDataKey<?>, @NotNull Object> data;

    private RecordingStart(@NotNull Game game,
                           @NotNull List<@NotNull Member> members, @Nullable SessionRules rules,
                           @NotNull Map<@NotNull StartDataKey<?>, @NotNull Object> data) {
        this.game = game;

        this.members = members;
        this.rules   = rules;

        this.data = data;
    }

    /**
     * @return the game, between ticks before its first recorded tick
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
    public <T> @Nullable T find(@NotNull StartDataKey<T> key) {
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
    public <T> @NotNull T get(@NotNull StartDataKey<T> key) {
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
    public <T> @NotNull RecordingStart with(@NotNull StartDataKey<T> key, @NotNull T value) {
        Builder copy = new Builder(this.game).setRules(this.rules);

        for (Member member : this.members) {
            copy.addMember(member.getName(), member.findPlayer());
        }

        for (Map.Entry<StartDataKey<?>, Object> entry : this.data.entrySet()) {
            copy.data.put(entry.getKey(), entry.getValue());
        }

        return copy.set(key, value).build();
    }
}

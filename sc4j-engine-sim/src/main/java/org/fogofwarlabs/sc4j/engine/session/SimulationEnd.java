package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Describes why a game shown on a {@link GameStage} ended: a reason key, a human-readable message and named details. The engine defines the
 * reasons {@link #OUTCOME_REASON}, {@link #FINISHED_REASON}, {@link #ERROR_REASON}, {@link #STALLED_REASON}, {@link #DROPPED_REASON} and
 * {@link #LEFT_REASON}; a game can use other keys for its own reasons.
 * <p>
 * An end is immutable. {@link #toBuilder()} creates a builder for an end with other details or another message.
 */
public final class SimulationEnd {
    /**
     * The reason of a decided game.
     */
    public static final @NotNull String OUTCOME_REASON = "outcome";
    /**
     * The reason of a replay that reached its end.
     */
    public static final @NotNull String FINISHED_REASON = "finished";
    /**
     * The reason of a game that failed or could not start.
     */
    public static final @NotNull String ERROR_REASON = "error";
    /**
     * The reason of a game that was stopped in a tick that exceeded its time limit ({@link TickWatch}).
     */
    public static final @NotNull String STALLED_REASON = "stalled";
    /**
     * The reason of an undecided network game from which the other participants dropped the local participant.
     */
    public static final @NotNull String DROPPED_REASON = "dropped";
    /**
     * The reason of a game that was left without another end.
     */
    public static final @NotNull String LEFT_REASON = "left";

    /**
     * The detail of a decided game that names the outcome of the local player: {@code victory}, {@code defeat} or {@code draw}.
     */
    public static final @NotNull String RESULT_DETAIL = "result";
    /**
     * The detail of a game with {@link #STALLED_REASON} with the time limit that the tick exceeded, in milliseconds.
     */
    public static final @NotNull String MILLIS_DETAIL = "millis";

    /**
     * Builds {@link SimulationEnd} instances.
     */
    public static final class Builder {
        private final @NotNull String reason;
        private @NotNull String message;
        private final @NotNull Map<@NotNull String, @NotNull Object> details;

        /**
         * Creates a {@link Builder} instance with an empty message and no details.
         *
         * @param reason the key of the reason
         */
        public Builder(@NotNull String reason) {
            this.reason  = reason;
            this.message = "";
            this.details = new LinkedHashMap<>();
        }

        /**
         * Sets the human-readable message.
         *
         * @param message the message
         * @return this instance for chaining
         */
        public @NotNull Builder setMessage(@NotNull String message) {
            this.message = message;

            return this;
        }

        /**
         * Adds a detail after the others; a detail of the same name is replaced.
         *
         * @param name  the name of the detail
         * @param value the value, a {@link String}, {@link Boolean}, {@link Integer}, {@link Long} or {@link Double}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is of another type
         */
        public @NotNull Builder addDetail(@NotNull String name, @NotNull Object value) {
            if (!(value instanceof String || value instanceof Boolean ||
                  value instanceof Integer || value instanceof Long || value instanceof Double)) {
                throw Exceptions.newIllegalArgumentException("Invalid type of the detail {0}: {1}", name, value.getClass().getName());
            }

            this.details.put(name, value);

            return this;
        }

        /**
         * Builds a {@link SimulationEnd} instance of the reason, the message and the details.
         *
         * @return the created {@link SimulationEnd} instance
         */
        public @NotNull SimulationEnd build() {
            return new SimulationEnd(this);
        }
    }

    /**
     * Creates a {@link SimulationEnd} instance of a decided game with the reason {@link #OUTCOME_REASON} and, for a decided local player, the
     * detail {@link #RESULT_DETAIL}.
     *
     * @param localOutcome the outcome of the local player, or {@code null} for a game without local player
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd ofOutcome(@Nullable PlayerOutcome localOutcome) {
        Builder builder = new Builder(OUTCOME_REASON);

        if (localOutcome == null || localOutcome == PlayerOutcome.PLAYING) {
            return builder.setMessage("The game is decided.").build();
        }

        String result = localOutcome.name().toLowerCase(Locale.ROOT);

        return builder.setMessage("The game is decided: " + result + ".").addDetail(RESULT_DETAIL, result).build();
    }

    /**
     * Creates a {@link SimulationEnd} instance of a game that failed or could not start.
     * <p>
     * If the failure is or was caused by a {@link StalledTickException}, the end has the reason {@link #STALLED_REASON}, the message of that
     * exception and the detail {@link #MILLIS_DETAIL}. Otherwise it has the reason {@link #ERROR_REASON} and the message of the failure, or
     * its class name if it has none.
     *
     * @param failure the failure
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd ofFailure(@NotNull Throwable failure) {
        StalledTickException stalled = StalledTickException.find(failure);

        if (stalled != null) {
            return new Builder(STALLED_REASON).setMessage(String.valueOf(stalled.getMessage()))
                                              .addDetail(MILLIS_DETAIL, stalled.getTimeLimit())
                                              .build();
        }

        String message = failure.getMessage();

        return new Builder(ERROR_REASON).setMessage(message != null ? message : failure.getClass().getName()).build();
    }


    private final @NotNull String reason;
    private final @NotNull String message;
    private final @NotNull Map<@NotNull String, @NotNull Object> details;

    private SimulationEnd(@NotNull Builder builder) {
        this.reason  = builder.reason;
        this.message = builder.message;
        this.details = Collections.unmodifiableMap(new LinkedHashMap<>(builder.details));
    }

    /**
     * @return the key of the reason
     */
    public @NotNull String getReason() {
        return this.reason;
    }

    /**
     * @return the human-readable message, empty if none was set
     */
    public @NotNull String getMessage() {
        return this.message;
    }

    /**
     * @return the details by name in the order they were added, unmodifiable, with values of the types {@link Builder#addDetail} accepts
     */
    public @NotNull Map<@NotNull String, @NotNull Object> getDetails() {
        return this.details;
    }


    /**
     * Creates a {@link Builder} instance with the reason, the message and the details of this end, for example to add details to an end that the
     * engine created.
     *
     * @return the created {@link Builder} instance
     */
    public @NotNull Builder toBuilder() {
        Builder builder = new Builder(this.reason).setMessage(this.message);

        builder.details.putAll(this.details);

        return builder;
    }

    /**
     * @return the reason, the message and the details, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "SimulationEnd[" + this.reason + ", " + this.message + ", " + this.details + "]";
    }
}

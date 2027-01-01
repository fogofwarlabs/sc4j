package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.SnapshotIntervalSetting;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds how this machine runs the network games of a room: the turn rates a host chooses from, the latency, jitter and loss its game and message
 * links add ({@link DelayedDatagramLink}), the transport's timing, how a tick-stamped game takes the ticks between two snapshots, and how long
 * the room waits for the other machines to be ready before it drops them ({@link RoomSession#reportReady()}). Settings are immutable; the
 * {@code with} methods create changed copies.
 * <p>
 * The turn rates come from the game's tick rate: a turn spans the ticks of one second divided by the turn rate, rounded, and at least one tick.
 * The rates are those of {@link #TURN_RATES} whose turn is at least one tick, or the ticks of one second alone for a slower game. A room's
 * published description carries its turn rate as one byte of mod data ({@link #createTurnRateData()}, {@link #readTurnRate(RoomDescription)}).
 */
public final class NetworkGameSettings {
    /**
     * The turn rates a host chooses from, in turns per second, as far as the game's tick rate allows them.
     */
    public static final @NotNull List<@NotNull Integer> TURN_RATES = List.of(5, 10, 20);
    /**
     * The turn rate of a room whose host chose none, in turns per second, if the game's tick rate allows it.
     */
    public static final int DEFAULT_TURN_RATE = 10;
    /**
     * The input delay in turns: the turns between the submission of a command and its execution.
     */
    public static final int LATENCY_TURNS = 2;

    private static final int MICROSECONDS_PER_SECOND = 1_000_000;
    private static final int TURN_RATE_DATA_LENGTH = 1;
    private static final int UNSIGNED_BYTE = 0xFF;
    private static final long TRANSPORT_DROP_MILLIS = -1L;

    private final @NotNull TickRate tickRate;
    private final int ticksPerSecond;
    private final @NotNull List<@NotNull Integer> turnRates;

    private final @NotNull LinkConditions linkConditions;
    private final @NotNull TransportTimeouts timeouts;
    private final @NotNull SnapshotIntervalSetting snapshotIntervalSetting;
    private final long readyDropMillis;

    /**
     * Creates a {@link NetworkGameSettings} instance of plain links, the engine's transport timing ({@link TransportTimeouts#DEFAULTS}) and the
     * snapshot interval a tick-stamped game's session chooses ({@link SnapshotIntervalSetting#adaptive()}), whose rooms drop the machines that are
     * not ready after the transport's drop time of a disconnected participant.
     *
     * @param tickRate the tick rate the games start at, such as the game definition's
     */
    public NetworkGameSettings(@NotNull TickRate tickRate) {
        this(tickRate, LinkConditions.NONE, TransportTimeouts.DEFAULTS, SnapshotIntervalSetting.adaptive(), TRANSPORT_DROP_MILLIS);
    }

    private NetworkGameSettings(@NotNull TickRate tickRate,
                                @NotNull LinkConditions linkConditions, @NotNull TransportTimeouts timeouts,
                                @NotNull SnapshotIntervalSetting snapshotIntervalSetting, long readyDropMillis) {
        int secondTicks = (int) Math.max(1L, tickRate.toTicks(MICROSECONDS_PER_SECOND));
        List<Integer> rates = new ArrayList<>();

        for (int rate : TURN_RATES) {
            if (rate <= secondTicks) {
                rates.add(rate);
            }
        }

        if (rates.isEmpty()) {
            rates.add(secondTicks);
        }

        this.tickRate       = tickRate;
        this.ticksPerSecond = secondTicks;
        this.turnRates      = List.copyOf(rates);

        this.linkConditions          = linkConditions;
        this.timeouts                = timeouts;
        this.snapshotIntervalSetting = snapshotIntervalSetting;
        this.readyDropMillis         = readyDropMillis;
    }

    /**
     * @return the tick rate the games start at
     */
    public @NotNull TickRate getTickRate() {
        return this.tickRate;
    }

    /**
     * @return the ticks of one second at the tick rate the games start at, at least one
     */
    public int getTicksPerSecond() {
        return this.ticksPerSecond;
    }

    /**
     * @return the turn rates a host chooses from, in turns per second, in ascending order
     */
    public @NotNull List<@NotNull Integer> getTurnRates() {
        return this.turnRates;
    }

    /**
     * @return the turn rate of a room whose host chose none: {@value #DEFAULT_TURN_RATE} if offered, otherwise the lowest offered rate
     */
    public int getDefaultTurnRate() {
        return this.turnRates.contains(DEFAULT_TURN_RATE) ? DEFAULT_TURN_RATE : this.turnRates.getFirst();
    }

    /**
     * @return the latency, jitter and loss of every sent game and message datagram, {@link LinkConditions#NONE} unless set
     */
    public @NotNull LinkConditions getLinkConditions() {
        return this.linkConditions;
    }

    /**
     * @return the resend time and the waiting times of the games' transport, {@link TransportTimeouts#DEFAULTS} unless set
     */
    public @NotNull TransportTimeouts getTimeouts() {
        return this.timeouts;
    }

    /**
     * @return how this machine's tick-stamped games take the ticks between two snapshots, {@link SnapshotIntervalSetting#adaptive()} unless set
     */
    public @NotNull SnapshotIntervalSetting getSnapshotIntervalSetting() {
        return this.snapshotIntervalSetting;
    }

    /**
     * @return the time in milliseconds a room waits, after this machine reported it is ready, for the other machines before it drops them, by default the drop time of a disconnected participant of {@link #getTimeouts()}
     */
    public long getReadyDropMillis() {
        if (this.readyDropMillis == TRANSPORT_DROP_MILLIS) {
            return this.timeouts.getWaitingTimes().getDropMillis(ConnectionState.DISCONNECTED);
        }

        return this.readyDropMillis;
    }


    /**
     * Creates the turn timing of a turn rate: the ticks of a turn and the latency of {@value #LATENCY_TURNS} turns.
     *
     * @param turnRate the turn rate, one of {@link #getTurnRates()}
     * @return the created {@link TurnSchedule} instance
     * @throws IllegalArgumentException if the turn rate is not one of {@link #getTurnRates()}
     */
    public @NotNull TurnSchedule createSchedule(int turnRate) {
        if (!this.turnRates.contains(turnRate)) {
            throw Exceptions.newIllegalArgumentException("Invalid turn rate {0}; the rates are {1}.", turnRate, this.turnRates);
        }

        return new TurnSchedule(this.getTicksPerTurn(turnRate), LATENCY_TURNS);
    }

    /**
     * Creates the turn-based session rules of a turn rate ({@link #createSchedule}).
     *
     * @param turnRate the turn rate, one of {@link #getTurnRates()}
     * @return the created {@link SessionRules} instance
     * @throws IllegalArgumentException if the turn rate is not one of {@link #getTurnRates()}
     */
    public @NotNull SessionRules createTurnBasedRules(int turnRate) {
        return SessionRules.turnBased(this.createSchedule(turnRate));
    }

    /**
     * Reads the turn rate of session rules.
     *
     * @param rules the rules
     * @return the offered turn rate whose turn spans the ticks of the rules' turns, or {@link #getDefaultTurnRate()} for other rules
     */
    public int readTurnRate(@NotNull SessionRules rules) {
        TurnSchedule schedule = rules.findTurnSchedule();

        if (schedule != null) {
            for (int rate : this.turnRates) {
                if (this.getTicksPerTurn(rate) == schedule.getTicksPerTurn()) {
                    return rate;
                }
            }
        }

        return this.getDefaultTurnRate();
    }

    /**
     * Reads the turn rate of a room from its published description's mod data ({@link #createTurnRateData()}).
     *
     * @param description the room's description
     * @return the room's turn rate, or {@link #getDefaultTurnRate()} if its mod data names none of the offered rates
     */
    public int readTurnRate(@NotNull RoomDescription description) {
        byte[] data = description.getModData();
        int rate = data.length == TURN_RATE_DATA_LENGTH ? data[0] & UNSIGNED_BYTE : 0;

        return this.turnRates.contains(rate) ? rate : this.getDefaultTurnRate();
    }

    /**
     * Creates the mod data of a room that publishes its turn rate ({@link #readTurnRate(SessionRules)}) as one byte.
     *
     * @return the created {@link RoomModData} instance
     */
    public @NotNull RoomModData createTurnRateData() {
        return room -> new byte[]{(byte) this.readTurnRate(room.getRules())};
    }

    private int getTicksPerTurn(int turnRate) {
        return Math.max(1, (this.ticksPerSecond + turnRate / 2) / turnRate);
    }


    /**
     * Creates these settings with game and message links that add latency, jitter and loss ({@link DelayedDatagramLink}).
     *
     * @param changed the latency, jitter and loss of every sent datagram
     * @return the created {@link NetworkGameSettings} instance
     */
    public @NotNull NetworkGameSettings withLinkConditions(@NotNull LinkConditions changed) {
        return new NetworkGameSettings(this.tickRate, changed, this.timeouts, this.snapshotIntervalSetting, this.readyDropMillis);
    }

    /**
     * Creates these settings with another timing of the games' transport, for example other waiting times.
     *
     * @param changed the resend time and the waiting times
     * @return the created {@link NetworkGameSettings} instance
     */
    public @NotNull NetworkGameSettings withTimeouts(@NotNull TransportTimeouts changed) {
        return new NetworkGameSettings(this.tickRate, this.linkConditions, changed, this.snapshotIntervalSetting, this.readyDropMillis);
    }

    /**
     * Creates these settings with another way of this machine's tick-stamped games to take the ticks between two snapshots.
     *
     * @param changed how the games take the ticks between two snapshots
     * @return the created {@link NetworkGameSettings} instance
     */
    public @NotNull NetworkGameSettings withSnapshotIntervalSetting(@NotNull SnapshotIntervalSetting changed) {
        return new NetworkGameSettings(this.tickRate, this.linkConditions, this.timeouts, changed, this.readyDropMillis);
    }

    /**
     * Creates these settings with another time a room waits for the other machines to be ready before it drops them.
     *
     * @param changed the time in milliseconds after this machine reported it is ready, at least {@code 0}
     * @return the created {@link NetworkGameSettings} instance
     * @throws IllegalArgumentException if the time is negative
     */
    public @NotNull NetworkGameSettings withReadyDropMillis(long changed) {
        if (changed < 0L) {
            throw Exceptions.newIllegalArgumentException("Invalid ready drop time: {0} ms", changed);
        }

        return new NetworkGameSettings(this.tickRate, this.linkConditions, this.timeouts, this.snapshotIntervalSetting, changed);
    }
}

package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.lockstep.DesyncListener;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitPolicy;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameStartSource;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.DatagramLockstepTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.NetworkTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates what a {@link NetworkGame} needs beside the game of the start's setup ({@link GameSource}): the time this machine's game is created
 * ({@link #createGame}), the game and message links (for example with added latency to try a game under bad network conditions), the
 * transport's timing with its waiting times, the delay policy, the prediction and the snapshot interval of a tick-stamped session, the
 * policy of the waiting state's countdown, the pacer of the game's new ticks and the recorder of the game's ticks. The desyncs and departures
 * go to the network game's listeners ({@link NetworkGame#addDesyncListener}, {@link NetworkGame#addDepartureListener}). Every method has the
 * engine default, so a mod overrides only where it differs ({@link #defaults()} for none).
 * <p>
 * Three methods replace one layer of the engine defaults and keep the others:
 * <ul>
 *     <li>{@link #createTransport}: the game's transport, by default the engine's {@link DatagramLockstepTransport} on the network's game port
 *     ({@link NetworkGameStart#createTransport}); a game with its own transport (a relay, another protocol) keeps the session, the messages,
 *     the start barrier, the departures and the statistics.</li>
 *     <li>{@link #createSimulation} and {@link #getInputsWrapper}: the simulation the session runs and the wrapper of the session's inputs, by
 *     default a new simulation of the game and none; a game whose simulation exists before its session or whose tick has phases of its own
 *     keeps the engine's sessions.</li>
 *     <li>{@link #createSession}: the session, by default the one the start's rules name with this factory's policy, prediction and snapshot
 *     interval and the network game's receivers of desyncs and departures ({@link NetworkGameStart#createNetworkSession}); a game with its
 *     own session keeps the transport, the messages, the start barrier, the departures and the statistics.</li>
 * </ul>
 * The lobby is replaced through the game's {@link GameStartSource}.
 *
 * @param <A> the type of the network's addresses
 */
public interface NetworkGameFactory<A> {
    /**
     * The tick durations of owed time beyond one tick that the default pacer ({@link #createPacer}) keeps while ticks wait for turns, unless the
     * factory names its own ({@link #getLagTicks}).
     */
    int DEFAULT_LAG_TICKS = 4;

    /**
     * Creates a {@link NetworkGameFactory} instance with the engine defaults only.
     *
     * @param <A> the type of the network's addresses
     * @return the created {@link NetworkGameFactory} instance
     */
    static <A> @NotNull NetworkGameFactory<A> defaults() {
        return new NetworkGameFactory<>() {
        };
    }


    /**
     * Creates the link of the game's transport over the network's game port.
     *
     * @param port  the network's game port
     * @param start the started game
     * @return the link, by default the port itself
     */
    default @NotNull DatagramLink<A> createGameLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
        return port;
    }

    /**
     * Creates the link of the game's messages ({@link PeerMessages}) over the network's message port.
     *
     * @param port  the network's message port
     * @param start the started game
     * @return the link, by default the port itself
     */
    default @NotNull DatagramLink<A> createMessageLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
        return port;
    }

    /**
     * @return the resend time and the waiting times of the game's transport, by default {@link TransportTimeouts#DEFAULTS}
     */
    default @NotNull TransportTimeouts getTimeouts() {
        return TransportTimeouts.DEFAULTS;
    }

    /**
     * Creates this machine's transport of the game.
     *
     * @param start   the started game
     * @param network the network of the game, which closes the ports the transport opens
     * @param clock   the clock of the resends and timeouts
     * @return the created transport
     * @throws IllegalStateException if the game port is open already or the network cannot keep a participant reachable
     * @implSpec The engine's lockstep transport over the link of {@link #createGameLink} on the network's game port, with the network's
     *         reachability and {@link #getTimeouts()} ({@link NetworkGameStart#createTransport(DatagramLink, PeerReachability, NetworkClock,
     *         TransportTimeouts)}), whose waiting state takes {@link #getWaitPolicy()}.
     */
    default @NotNull NetworkTransport createTransport(@NotNull NetworkGameStart<A> start,
                                                      @NotNull GameNetwork<A> network, @NotNull NetworkClock clock) {
        DatagramLink<A> link = this.createGameLink(network.openPort(GameNetwork.GAME_PORT), start);
        DatagramLockstepTransport<A> transport = start.createTransport(link, network.getReachability(), clock, this.getTimeouts());

        transport.getWaitingState().setWaitPolicy(this.getWaitPolicy());

        return transport;
    }

    /**
     * Creates this machine's game of a start. The network game asks at the start and at every poll until a game is returned; then it creates
     * the simulation, the session and the recorder. The transport, the messages and the start stages ({@link NetworkGame#getStartBarrier()})
     * run from the start on. A game that loads later returns {@code null} until it is ready.
     *
     * @param start the started game
     * @param games the source of the game of the start's setup
     * @return the created game, or {@code null} if it is not ready yet
     * @implSpec The game of the start's setup ({@link GameSource#createGame}), at once.
     */
    default @Nullable Game createGame(@NotNull NetworkGameStart<A> start, @NotNull GameSource games) {
        return games.createGame(start.getSetup());
    }

    /**
     * Creates the simulation of this machine's game, which the session runs.
     *
     * @param game this machine's game ({@link #createGame})
     * @return the created simulation without inputs, by default {@code new Simulation(game)}
     */
    default @NotNull Simulation createSimulation(@NotNull Game game) {
        return new Simulation(game);
    }

    /**
     * @return the wrapper of the session's inputs into the inputs the simulation runs, by default {@link SessionInputsWrapper#NONE}
     */
    default @NotNull SessionInputsWrapper getInputsWrapper() {
        return SessionInputsWrapper.NONE;
    }

    /**
     * Creates this machine's session of the game over its simulation and transport.
     *
     * @param simulation        the simulation of this machine's game ({@link #createSimulation}), without inputs
     * @param start             the started game
     * @param transport         this machine's transport ({@link #createTransport})
     * @param commands          the command types of the game by id
     * @param desyncListener    the receiver of detected desyncs, which hands them to the network game's listeners
     * @param departureListener the receiver of the transport's departures, which hands them to the network game's listeners
     * @return the created session
     * @implSpec The session the start's rules name ({@link NetworkGameStart#createNetworkSession}), with {@link #getInputsWrapper()},
     *         {@link #createDelayPolicy()}, {@link #getPrediction()}, {@link #getSnapshotIntervalSetting()} and the two receivers; the history
     *         of {@link #getStateHashHistory()}, if any, is attached to it ({@link StateHashHistory#attach}).
     */
    default @NotNull NetworkSession createSession(@NotNull Simulation simulation, @NotNull NetworkGameStart<A> start,
                                                  @NotNull NetworkTransport transport, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                  @NotNull DesyncListener desyncListener, @NotNull PeerDepartureListener departureListener) {
        NetworkSession session = start.createNetworkSession(simulation, this.getInputsWrapper(), transport, commands,
                                                            this.createDelayPolicy(), this.getPrediction(), this.getSnapshotIntervalSetting(),
                                                            desyncListener, departureListener);
        StateHashHistory history = this.getStateHashHistory();

        if (history != null) {
            history.attach(simulation, session.getHashExchange());
        }

        return session;
    }

    /**
     * Creates the choice of the local delay and mode of a tick-stamped session; a turn-based session takes none.
     *
     * @return the created policy, by default an {@link AdaptiveDelayPolicy}
     */
    default @NotNull DelayPolicy createDelayPolicy() {
        return new AdaptiveDelayPolicy();
    }

    /**
     * @return the prediction of the missing remote inputs of a tick-stamped session, by default {@link InputPrediction#NO_COMMANDS}
     */
    default @NotNull InputPrediction getPrediction() {
        return InputPrediction.NO_COMMANDS;
    }

    /**
     * Returns how a tick-stamped session's timeline on this machine takes the ticks between two snapshots
     * ({@link RollbackSession#setSnapshotIntervalSetting}); each machine chooses its own, and a turn-based session takes none.
     *
     * @return the setting, by default {@link SnapshotIntervalSetting#adaptive()} for an interval the session chooses from the measured costs
     */
    default @NotNull SnapshotIntervalSetting getSnapshotIntervalSetting() {
        return SnapshotIntervalSetting.adaptive();
    }

    /**
     * @return the history of this machine's state hashes for a desync report, or {@code null} (the default) to keep none
     */
    default @Nullable StateHashHistory getStateHashHistory() {
        return null;
    }

    /**
     * @return the policy that may hold the waiting countdown of the default transport, by default {@link WaitPolicy#NEVER_HOLDS}
     */
    default @NotNull WaitPolicy getWaitPolicy() {
        return WaitPolicy.NEVER_HOLDS;
    }

    /**
     * @return the tick durations of owed time beyond one tick that the default pacer ({@link #createPacer}) keeps while ticks wait for turns, at least {@code 0}
     * @implSpec {@value #DEFAULT_LAG_TICKS}.
     */
    default int getLagTicks() {
        return DEFAULT_LAG_TICKS;
    }

    /**
     * Creates the pacer of this machine's game's new ticks ({@link NetworkGame#runDueTicks}), which the network game creates with the game's
     * session. The game supplies the tick rate through its clock, which its commands and phases may change during the game; a tick that cannot
     * run for a missing turn keeps its time within the pacer's {@link OwedTimePolicy}.
     *
     * @param game this machine's game ({@link #createGame})
     * @return the created pacer
     * @throws IllegalArgumentException if the lag ticks ({@link #getLagTicks}) are negative
     * @implSpec A pacer that follows the game's clock ({@link SimulationPacer#setGameClock}) and keeps the owed time up to the lag ticks
     *         ({@link #getLagTicks}) beyond one tick ({@link OwedTimePolicy#withinLagTicks}), with the pacer's other defaults.
     */
    default @NotNull SimulationPacer createPacer(@NotNull Game game) {
        SimulationPacer pacer = new SimulationPacer(game.getClock().getTickRate());

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagTicks(this.getLagTicks()));
        pacer.setGameClock(game.getClock());

        return pacer;
    }

    /**
     * Creates the recorder of this machine's game, which hears every tick and command from the first tick on, for example a replay recorder
     * ({@link GameFileFormat#createRecording}). The start holds the members of the room in peer number order with their names and players, and
     * the session's rules ({@link NetworkGameStart#createRecordingStart}).
     *
     * @param start the start of this machine's game, created from the start's setup, before its first tick
     * @return the created recorder, or {@code null} (the default) to record nothing
     */
    default @Nullable TickRecorder createRecorder(@NotNull RecordingStart start) {
        return null;
    }
}

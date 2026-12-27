package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Tests that a {@link SessionProfile} measures a game session in a profile and that the report of the whole session holds what its sources
 * describe.
 */
final class SessionProfileTest {
    private static final int TICK_MILLISECONDS = 10;
    private static final long FIRST_SECONDS = 4;
    private static final long SECOND_SECONDS = 6;

    /**
     * A driver that runs every tick at once.
     */
    private static final class PlainDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private PlainDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        @Override
        public boolean runTick() {
            this.simulation.tick();

            return true;
        }
    }

    /**
     * A network status with fixed statistics.
     */
    private static final class FixedStatus implements SessionStatus {
        private final @NotNull SessionStatistics statistics;

        private FixedStatus(@NotNull SessionStatistics statistics) {
            this.statistics = statistics;
        }

        @Override
        public @NotNull SessionRoster getRoster() {
            throw Exceptions.newUnsupportedOperationException("A fixed status has no roster.");
        }

        @Override
        public @NotNull List<@NotNull PeerDeparture> getDepartures() {
            return List.of();
        }

        @Override
        public @Nullable WaitingState getWaitingState() {
            return null;
        }

        @Override
        public @NotNull SessionStatistics getStatistics() {
            return this.statistics;
        }

        @Override
        public boolean isSettled() {
            return true;
        }

        @Override
        public void dropWaitingPeers() {
        }

        @Override
        public void leave(@NotNull DepartureReason reason) {
        }
    }

    private static @NotNull GameSession createSession(@Nullable SessionStatus status) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();
        Game game = Game.create(new GameDefinition.Builder().build(), setup);
        LocalInputs local = new LocalInputs();
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        return SessionFactory.createNetwork(new DirectWorkService().getRoot(), new PlainDriver(new Simulation(game, local)),
                                            commands, null, local, status);
    }

    @Test
    void the_session_report_describes_the_network_session_and_the_sources_are_detached_after_it() {
        Profile profile = new Profile("test", Duration.ofSeconds(100), () -> 0L);
        SessionProfile measured = new SessionProfile(profile, null);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));
        SessionStatistics statistics = new SessionStatistics(12, 10, 2, InputMode.DELAY, 3, 14, 1, 0,
                                                             SessionStatistics.UNKNOWN, SessionStatistics.UNKNOWN, SessionStatistics.UNKNOWN);
        SessionStatus status = new FixedStatus(statistics);

        measured.start(createSession(status), pacer);

        Assertions.assertTrue(profile.isSessionRunning());
        Assertions.assertTrue(measured.isMeasuring());
        Assertions.assertSame(measured.getPacerProfile(), pacer.getObserver());

        profile.beginFrame();
        profile.endFrame();

        ProfileReport report = measured.end();

        Assertions.assertNotNull(report);
        Assertions.assertTrue(report.isSession());
        Assertions.assertEquals(1, report.getNotes().size());
        Assertions.assertEquals(SessionProfileSource.NAME, report.getNotes().getFirst().getName());
        Assertions.assertEquals(new SessionProfileSource(status).describe(), report.getNotes().getFirst().getText());
        Assertions.assertFalse(profile.isSessionRunning());
        Assertions.assertFalse(measured.isMeasuring());
        Assertions.assertNull(pacer.getObserver(), "the pacer is detached");
        Assertions.assertNull(measured.end(), "an ended session is not ended again");

        profile.startSession();

        ProfileReport next = profile.endSession();

        Assertions.assertNotNull(next);
        Assertions.assertEquals(List.of(), next.getNotes(), "the sources are removed from the profile");
    }

    @Test
    void a_game_session_measured_again_goes_on_in_the_same_session_of_the_profile() {
        long[] now = {0L};
        Profile profile = new Profile("test", Duration.ofSeconds(100), () -> now[0]);
        SessionProfile measured = new SessionProfile(profile, null);
        SimulationPacer first = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));
        SimulationPacer second = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));

        measured.start(createSession(null), first);
        now[0] += TimeUnit.SECONDS.toNanos(FIRST_SECONDS);
        measured.start(createSession(null), second);
        now[0] += TimeUnit.SECONDS.toNanos(SECOND_SECONDS);

        Assertions.assertNull(first.getObserver(), "the pacer measured before is detached");
        Assertions.assertSame(measured.getPacerProfile(), second.getObserver());

        ProfileReport report = measured.end();

        Assertions.assertNotNull(report);
        Assertions.assertEquals(FIRST_SECONDS + SECOND_SECONDS, report.getSeconds(), 1e-9);
        Assertions.assertEquals(List.of(), report.getNotes(), "a session without network status adds no note");
    }
}

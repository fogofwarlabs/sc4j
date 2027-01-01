package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Tests the tick rate of a {@link GameClock}: it starts at the game definition's, is part of the state hash, changes at the tick whose commands
 * set it, and comes back with a restored snapshot, so the restored game changes it again at the same tick. Tests that the boundary count tells
 * ticks and pauses apart.
 */
final class GameClockTest {
    private static final @NotNull TickRate NOMINAL_RATE = TickRate.ofMillis(42);
    private static final @NotNull TickRate SLOW_RATE = TickRate.ofMillis(84);

    private static final int CHANGE_TICK = 3;
    private static final int LATER_TICK = 6;

    @Test
    void the_clock_starts_at_the_tick_rate_of_the_game_definition() {
        Game game = createGame();

        Assertions.assertEquals(NOMINAL_RATE, game.getClock().getTickRate());
        Assertions.assertEquals(NOMINAL_RATE, game.getDefinition().getTickRate());
    }

    @Test
    void the_tick_rate_is_part_of_the_state_hash() {
        Simulation first = new Simulation(createGame());
        Simulation second = new Simulation(createGame());

        Assertions.assertEquals(first.computeTickHash(), second.computeTickHash());

        second.getGame().getClock().setTickRate(SLOW_RATE);

        Assertions.assertNotEquals(first.computeTickHash(), second.computeTickHash(), "a game at another speed is another state");
        Assertions.assertEquals(NOMINAL_RATE, second.getGame().getDefinition().getTickRate(), "the definition keeps the starting rate");
    }

    @Test
    void a_command_changes_the_tick_rate_at_its_tick_and_a_restore_brings_back_the_rate_of_the_restored_tick() throws IOException {
        Game game = createGame();
        Simulation simulation = new Simulation(game, (commandGame, tick, sink) -> {
            if (tick == CHANGE_TICK) {
                commandGame.getClock().setTickRate(SLOW_RATE);
            }
        });
        StateSnapshotBuffer before = new StateSnapshotBuffer();
        StateSnapshotBuffer after = new StateSnapshotBuffer();

        runTo(simulation, CHANGE_TICK);
        before.capture(game, true);

        Assertions.assertEquals(NOMINAL_RATE, game.getClock().getTickRate());

        simulation.tick();

        Assertions.assertEquals(SLOW_RATE, game.getClock().getTickRate(), "the commands of a tick change the rate at that tick");

        runTo(simulation, LATER_TICK);
        after.capture(game, true);
        simulation.restore(before, false);

        Assertions.assertEquals(CHANGE_TICK, simulation.getTick());
        Assertions.assertEquals(NOMINAL_RATE, game.getClock().getTickRate(), "a restore before the change brings back the earlier rate");

        simulation.restore(after, false);

        Assertions.assertEquals(SLOW_RATE, game.getClock().getTickRate(), "a restore after the change brings back the changed rate");

        simulation.restore(before, false);
        runTo(simulation, LATER_TICK);

        Assertions.assertEquals(after.getStateHash(), simulation.computeTickHash(), "the restored game changes the rate again at the same tick");
        Assertions.assertEquals(SLOW_RATE, game.getClock().getTickRate());
    }

    @Test
    void the_boundary_count_is_the_same_through_a_tick_and_through_the_pause_after_it() {
        List<Long> seen = new ArrayList<>();
        TickPhase phase = new TickPhase() {
            @Override
            public @NotNull PhaseSchedule getSchedule() {
                return PhaseSchedule.EVERY_TICK;
            }

            @Override
            public void run(@NotNull Game game) {
                seen.add(game.getClock().getBoundaryCount());
            }
        };
        Game game = createGame(new GameDefinition.Builder().addTickPhase(phase).addTickPhase(phase));
        GameClock clock = game.getClock();
        Simulation simulation = new Simulation(game);
        List<Long> boundaries = new ArrayList<>(List.of(clock.getBoundaryCount()));

        simulation.setupTick();
        boundaries.add(clock.getBoundaryCount());
        simulation.tick();
        boundaries.add(clock.getBoundaryCount());

        Assertions.assertEquals(boundaries.getLast(), clock.getBoundaryCount(), "nothing passes a boundary between two ticks");

        clock.setPaused(true);
        simulation.tick();
        boundaries.add(clock.getBoundaryCount());

        Assertions.assertEquals(6, seen.size());

        for (int position = 0; position < seen.size(); position += 2) {
            Assertions.assertEquals(seen.get(position), seen.get(position + 1), "the phases of a tick are between the same boundaries");

            boundaries.add(seen.get(position));
        }

        Assertions.assertEquals(boundaries.size(), new HashSet<>(boundaries).size(), "each tick and each pause has a count of its own");
    }


    private static void runTo(@NotNull Simulation simulation, int tick) {
        while (simulation.getTick() < tick) {
            simulation.tick();
        }
    }

    private static @NotNull Game createGame() {
        return createGame(new GameDefinition.Builder().setTickRate(NOMINAL_RATE));
    }

    private static @NotNull Game createGame(GameDefinition.@NotNull Builder definition) {
        return Game.create(definition.build(), new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build());
    }
}

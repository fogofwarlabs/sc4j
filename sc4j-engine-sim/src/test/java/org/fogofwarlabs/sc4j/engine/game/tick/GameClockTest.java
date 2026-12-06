package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the tick rate of a {@link GameClock}: it starts at the game definition's, is part of the state hash, changes at the tick whose commands
 * set it, and comes back with a restored snapshot, so the restored game changes it again at the same tick.
 */
final class GameClockTest {
    private static final @NotNull TickRate NOMINAL_RATE = TickRate.ofMilliseconds(42);
    private static final @NotNull TickRate SLOW_RATE = TickRate.ofMilliseconds(84);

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
        before.capture(game);

        Assertions.assertEquals(NOMINAL_RATE, game.getClock().getTickRate());

        simulation.tick();

        Assertions.assertEquals(SLOW_RATE, game.getClock().getTickRate(), "the commands of a tick change the rate at that tick");

        runTo(simulation, LATER_TICK);
        after.capture(game);
        simulation.restore(before);

        Assertions.assertEquals(CHANGE_TICK, simulation.getTick());
        Assertions.assertEquals(NOMINAL_RATE, game.getClock().getTickRate(), "a restore before the change brings back the earlier rate");

        simulation.restore(after);

        Assertions.assertEquals(SLOW_RATE, game.getClock().getTickRate(), "a restore after the change brings back the changed rate");

        simulation.restore(before);
        runTo(simulation, LATER_TICK);

        Assertions.assertEquals(after.getStateHash(), simulation.computeTickHash(), "the restored game changes the rate again at the same tick");
        Assertions.assertEquals(SLOW_RATE, game.getClock().getTickRate());
    }


    private static void runTo(@NotNull Simulation simulation, int tick) {
        while (simulation.getTick() < tick) {
            simulation.tick();
        }
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setTickRate(NOMINAL_RATE).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", new byte[0])).build());
    }
}

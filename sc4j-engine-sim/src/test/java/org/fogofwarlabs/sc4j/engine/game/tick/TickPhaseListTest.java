package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the order of the tick phases a game definition lists, inserted before or after the phases of a registered system included.
 */
final class TickPhaseListTest {
    private static final @NotNull SystemKey<TwoPhaseSystem> TWO_PHASES = SystemKey.of("twoPhases", TwoPhaseSystem.class);
    private static final @NotNull SystemKey<RecordingSystem> SINGLE = SystemKey.of("single", RecordingSystem.class);
    private static final @NotNull SystemKey<RecordingSystem> INSERTED = SystemKey.of("inserted", RecordingSystem.class);

    /**
     * Holds two phases of one system that record their names.
     */
    private static final class TwoPhaseSystem implements GameSystem {
        private final @NotNull TickPhase first;
        private final @NotNull TickPhase second;

        private TwoPhaseSystem(@NotNull String name, @NotNull List<@NotNull String> log) {
            this.first  = game -> log.add(name + " first");
            this.second = game -> log.add(name + " second");
        }

        @Override
        public void attach(@NotNull Game game) {
        }
    }

    /**
     * Records its name when it runs as its own phase.
     */
    private static final class RecordingSystem implements GameSystem, TickPhase {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> log;

        private RecordingSystem(@NotNull String name, @NotNull List<@NotNull String> log) {
            this.name = name;
            this.log  = log;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void run(@NotNull Game game) {
            this.log.add(this.name);
        }
    }

    @Test
    void add_tick_phase_before_should_insert_before_the_first_phase_of_the_anchor_system() {
        List<String> log = new ArrayList<>();
        GameDefinition definition = createBuilder(log).addTickPhaseBefore(TWO_PHASES, game -> log.add("x"))
                                                      .addTickPhaseBefore(TWO_PHASES, game -> log.add("y"))
                                                      .addTickPhaseBefore(SINGLE, INSERTED)
                                                      .addTickPhaseBefore(SINGLE, TWO_PHASES, system -> system.second)
                                                      .build();

        runTick(definition);

        Assertions.assertEquals(List.of("x", "y", "two first", "inserted", "two second", "single", "two second"), log);
    }

    @Test
    void add_tick_phase_after_should_insert_after_the_last_phase_of_the_anchor_system_in_call_order() {
        List<String> log = new ArrayList<>();
        GameDefinition definition = createBuilder(log).addTickPhaseAfter(TWO_PHASES, game -> log.add("x"))
                                                      .addTickPhaseAfter(TWO_PHASES, game -> log.add("y"))
                                                      .addTickPhaseAfter(SINGLE, INSERTED)
                                                      .addTickPhaseAfter(INSERTED, TWO_PHASES, system -> system.first)
                                                      .build();

        runTick(definition);

        Assertions.assertEquals(List.of("two first", "single", "inserted", "two first", "two second", "x", "y"), log);
    }

    @Test
    void add_tick_phase_after_should_keep_phases_inserted_around_the_inserted_phases_of_the_anchor_system() {
        List<String> log = new ArrayList<>();
        GameDefinition definition = createBuilder(log).addTickPhaseAfter(SINGLE, INSERTED)
                                                      .addTickPhaseBefore(INSERTED, game -> log.add("q"))
                                                      .addTickPhaseAfter(INSERTED, game -> log.add("r"))
                                                      .addTickPhaseAfter(SINGLE, game -> log.add("p"))
                                                      .build();

        runTick(definition);

        Assertions.assertEquals(List.of("two first", "single", "q", "inserted", "r", "p", "two second"), log);
    }

    @Test
    void add_tick_phase_before_and_after_should_reject_a_system_without_a_listed_phase() {
        List<String> log = new ArrayList<>();
        GameDefinition.Builder builder = new GameDefinition.Builder().useSystem(INSERTED, context -> new RecordingSystem("inserted", log))
                                                                     .addTickPhase(game -> log.add("x"));

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addTickPhaseBefore(INSERTED, game -> log.add("y")));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addTickPhaseAfter(SINGLE, INSERTED));
        Assertions.assertEquals(1, builder.build().getTickPhaseCount());
    }

    /**
     * Creates a builder with the phases {@code two first}, {@code single} and {@code two second}, in that order.
     */
    private static GameDefinition.@NotNull Builder createBuilder(@NotNull List<@NotNull String> log) {
        return new GameDefinition.Builder().useSystem(TWO_PHASES, context -> new TwoPhaseSystem("two", log))
                                           .useSystem(SINGLE, context -> new RecordingSystem("single", log))
                                           .useSystem(INSERTED, context -> new RecordingSystem("inserted", log))
                                           .addTickPhase(TWO_PHASES, system -> system.first)
                                           .addTickPhase(SINGLE)
                                           .addTickPhase(TWO_PHASES, system -> system.second);
    }

    private static void runTick(@NotNull GameDefinition definition) {
        new Simulation(Game.create(definition, new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build())).tick();
    }
}

package org.fogofwarlabs.sc4j.example.game;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests full games of the example without the runtime: two engine default computer players of North and South on Crossing gather ore, build,
 * train and fight until the annihilation victory decides the game, and the same seed gives the same state hash after every tick.
 */
final class ExampleGameTest {
    private static final long SEED = 0x5C4A_2026_1217L;

    @Test
    void two_computer_players_build_train_and_fight_until_one_is_annihilated() throws IOException {
        try (ExampleGameScenario scenario = new ExampleGameScenario()) {
            ExampleGameScenario.Outcome outcome = scenario.play(scenario.createSetup(SEED));

            Assertions.assertTrue(outcome.getTicks() < ExampleGameScenario.TICK_LIMIT, outcome.getOutcomes());
            Assertions.assertTrue(outcome.getOutcomes().equals("0=VICTORY 1=DEFEAT 2=PLAYING") ||
                                  outcome.getOutcomes().equals("0=DEFEAT 1=VICTORY 2=PLAYING"), outcome.getOutcomes());
            Assertions.assertTrue(outcome.getBuiltTypes().containsAll(List.of("north-barracks", "south-barracks")),
                                  outcome.getBuiltTypes().toString());
            Assertions.assertTrue(outcome.getBuiltTypes().contains("north-soldier") || outcome.getBuiltTypes().contains("north-archer"),
                                  outcome.getBuiltTypes().toString());
            Assertions.assertTrue(outcome.getBuiltTypes().contains("south-soldier") || outcome.getBuiltTypes().contains("south-slinger"),
                                  outcome.getBuiltTypes().toString());
        }
    }

    @Test
    void the_same_seed_gives_the_same_state_hash_after_every_game_tick() throws IOException {
        try (ExampleGameScenario first = new ExampleGameScenario(); ExampleGameScenario second = new ExampleGameScenario()) {
            ExampleGameScenario.Outcome firstOutcome = first.play(first.createSetup(SEED));
            ExampleGameScenario.Outcome secondOutcome = second.play(second.createSetup(SEED));

            ExampleGameAssert.assertSameGame(firstOutcome, secondOutcome);
        }
    }
}

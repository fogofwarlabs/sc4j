package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.command.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the game outcome decides a player once, announces it to its hooks, ends the game when every participant is decided, keeps a draw
 * over a snapshot, and that the surrender command decides a defeat for its player.
 */
final class GameOutcomeTest {
    private static final int SURRENDER_ID = 5;

    private final @NotNull List<@NotNull String> decisions;

    GameOutcomeTest() {
        this.decisions = new ArrayList<>();
    }

    @Test
    void decide_should_decide_a_player_once_and_end_the_game_when_every_participant_is_decided() {
        Game game = this.createGame();
        GameOutcome outcome = game.getOutcome();
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);

        Assertions.assertEquals(PlayerSet.of(3, first, second), outcome.getParticipants());
        Assertions.assertSame(PlayerOutcome.PLAYING, outcome.getOutcome(first));
        Assertions.assertFalse(outcome.isGameOver());
        Assertions.assertTrue(outcome.decide(first, PlayerOutcome.DEFEAT));
        Assertions.assertFalse(outcome.decide(first, PlayerOutcome.VICTORY));
        Assertions.assertSame(PlayerOutcome.DEFEAT, outcome.getOutcome(first));
        Assertions.assertFalse(outcome.isGameOver());
        Assertions.assertTrue(outcome.decide(second, PlayerOutcome.VICTORY));
        Assertions.assertTrue(outcome.isGameOver());
        Assertions.assertEquals(List.of("Player 0 DEFEAT", "Player 1 VICTORY"), this.decisions);
        Assertions.assertThrows(IllegalArgumentException.class, () -> outcome.decide(game.getPlayer(2), PlayerOutcome.PLAYING));
    }

    @Test
    void a_draw_decides_a_player_ends_the_game_and_survives_a_snapshot() throws IOException {
        Game game = this.createGame();
        GameOutcome outcome = game.getOutcome();
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        Assertions.assertTrue(outcome.decide(first, PlayerOutcome.DRAW));
        Assertions.assertTrue(outcome.decide(second, PlayerOutcome.DRAW));
        Assertions.assertFalse(outcome.decide(second, PlayerOutcome.VICTORY));
        Assertions.assertTrue(outcome.isGameOver());
        Assertions.assertEquals(List.of("Player 0 DRAW", "Player 1 DRAW"), this.decisions);

        snapshot.capture(game, true);

        Game restored = this.createGame();

        snapshot.restore(restored, false);

        Assertions.assertSame(PlayerOutcome.DRAW, restored.getOutcome().getOutcome(first));
        Assertions.assertTrue(restored.getOutcome().isGameOver());
    }

    @Test
    void surrender_command_should_decide_a_defeat_for_its_player() throws IOException {
        Game game = this.createGame();
        SurrenderCommandType surrender = new SurrenderCommandType(SURRENDER_ID);
        CommandOutput output = new CommandOutput();

        surrender.write(SurrenderCommand.INSTANCE, output);

        Assertions.assertEquals(0, output.getLength());
        Assertions.assertSame(SurrenderCommand.INSTANCE, CommandRegistry.readCommand(surrender, new CommandInput(output.toByteArray())));
        Assertions.assertThrows(IOException.class, () -> CommandRegistry.readCommand(surrender, new CommandInput(new byte[]{1})));

        surrender.execute(game, game.getPlayer(1), SurrenderCommand.INSTANCE);

        Assertions.assertSame(PlayerOutcome.DEFEAT, game.getOutcome().getOutcome(game.getPlayer(1)));
        Assertions.assertSame(PlayerOutcome.PLAYING, game.getOutcome().getOutcome(game.getPlayer(0)));
    }

    private void recordDecision(@NotNull PlayerOutcomeDecidedEvent event) {
        this.decisions.add(event.getPlayer() + " " + event.getOutcome());
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .addEventListeners((context, events) -> events.addListener(PlayerOutcomeDecidedEvent.TYPE, this::recordDecision));
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, Team.NONE, 2, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}

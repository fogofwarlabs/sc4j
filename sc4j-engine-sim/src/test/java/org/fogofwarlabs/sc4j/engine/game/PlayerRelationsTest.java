package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a game sets the player relations from the teams of its setup, that a relation change is directed, changes the player sets and is
 * announced, and that the relations are part of the state hash and the snapshot.
 */
final class PlayerRelationsTest {
    private static final int PLAYER_COUNT = 4;

    @Test
    void create_should_set_the_relations_from_the_teams_of_the_setup() {
        Game game = createGame();
        PlayerRelations relations = game.getRelations();
        Player first = game.getPlayer(0);
        Player teammate = game.getPlayer(1);
        Player opponent = game.getPlayer(2);
        Player neutral = game.getPlayer(3);

        Assertions.assertTrue(relations.isAlly(first, teammate));
        Assertions.assertTrue(relations.sharesVision(first, teammate));
        Assertions.assertTrue(relations.isEnemy(first, opponent));
        Assertions.assertFalse(relations.sharesVision(first, opponent));
        Assertions.assertSame(PlayerRelation.NEUTRAL, relations.getRelation(first, neutral));
        Assertions.assertSame(PlayerRelation.NEUTRAL, relations.getRelation(neutral, opponent));
        Assertions.assertTrue(relations.isAlly(neutral, neutral));
        Assertions.assertEquals(PlayerSet.of(PLAYER_COUNT, first, teammate), relations.getAllies(first));
        Assertions.assertEquals(PlayerSet.of(PLAYER_COUNT, opponent), relations.getEnemies(first));
        Assertions.assertEquals(PlayerSet.of(PLAYER_COUNT, first, teammate), relations.getVisionRecipients(first));
    }

    @Test
    void create_should_make_the_player_of_a_slot_without_team_an_enemy_of_every_other_player() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.COMPUTER, Team.of(0), 2, null))
                .build();
        Game game = Game.create(new GameDefinition.Builder().build(), setup);
        PlayerRelations relations = game.getRelations();
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);
        Player teamed = game.getPlayer(2);

        Assertions.assertTrue(relations.isEnemy(first, second));
        Assertions.assertTrue(relations.isEnemy(second, first));
        Assertions.assertTrue(relations.isEnemy(first, teamed));
        Assertions.assertTrue(relations.isEnemy(teamed, second));
        Assertions.assertFalse(relations.sharesVision(first, second));
    }

    @Test
    void set_relation_should_change_one_direction_and_the_state_hash() {
        Game game = createGame();
        PlayerRelations relations = game.getRelations();
        Player first = game.getPlayer(0);
        Player opponent = game.getPlayer(2);
        long hash = game.computeStateHash();

        relations.setRelation(first, opponent, PlayerRelation.ALLY);
        relations.setSharedVision(first, opponent, true);

        Assertions.assertTrue(relations.isAlly(first, opponent));
        Assertions.assertTrue(relations.isEnemy(opponent, first));
        Assertions.assertTrue(relations.getVisionRecipients(first).contains(opponent));
        Assertions.assertFalse(relations.getEnemies(first).contains(opponent));
        Assertions.assertNotEquals(hash, game.computeStateHash());
        Assertions.assertThrows(IllegalArgumentException.class, () -> relations.setRelation(first, first, PlayerRelation.ENEMY));
        Assertions.assertThrows(IllegalArgumentException.class, () -> relations.setSharedVision(first, first, false));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> relations.isAlly(first, new Player(2)));
    }

    @Test
    void a_change_should_be_announced_with_the_values_of_the_pair_and_an_unchanged_value_should_not() {
        List<String> changes = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder()
                .addEventListeners((context, events) -> events.addListener(PlayerRelationChangedEvent.TYPE, event -> changes.add(describe(event))))
                .build();
        Game game = Game.create(definition, createSetup());
        PlayerRelations relations = game.getRelations();
        Player first = game.getPlayer(0);
        Player opponent = game.getPlayer(2);

        Assertions.assertEquals(List.of(), changes, "the relations of the setup are not announced");

        relations.setRelation(first, opponent, PlayerRelation.ENEMY);
        relations.setRelation(first, opponent, PlayerRelation.ALLY);
        relations.setSharedVision(first, opponent, true);
        relations.setSharedVision(first, opponent, true);

        Assertions.assertEquals(List.of("Player 0 Player 2 ALLY false", "Player 0 Player 2 ALLY true"), changes);
    }

    @Test
    void read_snapshot_should_restore_the_relations_and_their_sets() throws IOException {
        Game game = createGame();
        PlayerRelations relations = game.getRelations();
        Player first = game.getPlayer(0);
        Player opponent = game.getPlayer(2);
        StateSnapshot snapshot = StateSnapshot.capture(game);
        long hash = game.computeStateHash();

        relations.setRelation(first, opponent, PlayerRelation.NEUTRAL);
        snapshot.restore(game);

        Assertions.assertTrue(relations.isEnemy(first, opponent));
        Assertions.assertEquals(PlayerSet.of(PLAYER_COUNT, opponent), relations.getEnemies(first));
        Assertions.assertEquals(hash, game.computeStateHash());
    }

    private static @NotNull String describe(@NotNull PlayerRelationChangedEvent event) {
        return event.getPlayer() + " " + event.getOtherPlayer() + " " + event.getRelation() + " " + event.isVisionShared();
    }

    private static @NotNull Game createGame() {
        return Game.create(new GameDefinition.Builder().build(), createSetup());
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(0), 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.of(0), 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, Team.of(1), 2, null))
                .addPlayer(new PlayerSlot(3, ControllerKind.NEUTRAL, Team.of(0), 3, null))
                .build();
    }
}

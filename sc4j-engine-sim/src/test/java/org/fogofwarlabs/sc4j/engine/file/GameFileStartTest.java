package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.content.type.DataKey;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a {@link GameFileStart} keeps the session members, the rules, the recording time and the start data, and rejects foreign players
 * and mistyped values.
 */
final class GameFileStartTest {
    private static final @NotNull DataKey<String> LOBBY_TITLE = DataKey.of("test:lobby-title", String.class);
    private static final @NotNull DataKey<Integer> LOBBY_SPEED = DataKey.of("test:lobby-speed", Integer.class);
    private static final long RECORDING_MILLIS = 1_798_000_000_000L;

    private static @NotNull Game createGame() {
        MapReference map = new MapReference("empty", 0L, new byte[0]);
        GameSetup setup = new GameSetup.Builder(map).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                                                    .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                                                    .build();

        return Game.create(new GameDefinition.Builder().build(), setup);
    }


    @Test
    void a_start_keeps_the_members_in_order_with_their_names_and_players() {
        Game game = createGame();
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);
        SessionRules rules = SessionRules.TICK_STAMPED_DEFAULTS;
        GameFileStart start = new GameFileStart.Builder(game).addMember("Morgan", second)
                                                             .addMember("Robin", null)
                                                             .addMember("Kim", first)
                                                             .setRules(rules)
                                                             .build();

        Assertions.assertSame(game, start.getGame());
        Assertions.assertSame(rules, start.findRules());
        Assertions.assertEquals(List.of("Morgan", "Robin", "Kim"), start.getMembers().stream().map(GameFileStart.Member::getName).toList());
        Assertions.assertTrue(start.getMembers().get(1).isObserver());
        Assertions.assertSame(second, start.getMembers().getFirst().findPlayer());
        Assertions.assertEquals("Kim", start.findMember(first).getName());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> start.getMembers().clear());
    }

    @Test
    void a_start_without_session_has_no_members_and_no_rules() {
        Game game = createGame();
        GameFileStart start = GameFileStart.of(game);

        Assertions.assertTrue(start.getMembers().isEmpty());
        Assertions.assertNull(start.findRules());
        Assertions.assertNull(start.findMember(game.getPlayer(0)));
        Assertions.assertNull(start.find(LOBBY_TITLE));
    }

    @Test
    void a_copy_with_start_data_keeps_the_start_and_adds_the_value() {
        Game game = createGame();
        GameFileStart start = new GameFileStart.Builder(game).addMember("Morgan", game.getPlayer(0)).set(LOBBY_SPEED, 3).build();
        GameFileStart copy = start.with(LOBBY_TITLE, "Morgan's game");

        Assertions.assertNull(start.find(LOBBY_TITLE));
        Assertions.assertEquals("Morgan's game", copy.get(LOBBY_TITLE));
        Assertions.assertEquals(3, copy.get(LOBBY_SPEED));
        Assertions.assertEquals("Morgan", copy.getMembers().getFirst().getName());
        Assertions.assertEquals(4, copy.with(LOBBY_SPEED, 4).get(LOBBY_SPEED));
        Assertions.assertThrows(IllegalArgumentException.class, () -> start.get(LOBBY_TITLE));
    }

    @Test
    void a_copy_with_a_recording_time_keeps_the_start_and_the_time_stays_through_other_copies() {
        Game game = createGame();
        GameFileStart start = new GameFileStart.Builder(game).addMember("Morgan", game.getPlayer(0)).set(LOBBY_SPEED, 3).build();
        GameFileStart timed = start.withRecordingMillis(RECORDING_MILLIS);

        Assertions.assertEquals(GameFileSummary.NO_RECORDING_TIME, start.getRecordingMillis(),
                                "a start has no recording time unless the app gives one");
        Assertions.assertEquals(RECORDING_MILLIS, timed.getRecordingMillis());
        Assertions.assertEquals(RECORDING_MILLIS, timed.with(LOBBY_TITLE, "Morgan's game").getRecordingMillis());
        Assertions.assertEquals(3, timed.get(LOBBY_SPEED));
        Assertions.assertEquals("Morgan", timed.getMembers().getFirst().getName());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void a_builder_refuses_a_player_of_another_game_and_a_value_of_another_type() {
        Game game = createGame();
        Player foreign = createGame().getPlayer(0);
        GameFileStart.Builder builder = new GameFileStart.Builder(game);
        DataKey raw = LOBBY_TITLE;

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addMember("Morgan", foreign));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.set(raw, 1));
    }
}

package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests which players of a game with teams, a neutral slot and an observer slot each {@link PlayerSelector} names.
 */
final class PlayerSelectorTest {
    private static final int NEUTRAL_SLOT = 3;
    private static final int OBSERVER_SLOT = 4;
    private static final int MISSING_SLOT = 6;

    private final @NotNull Game game;

    PlayerSelectorTest() {
        this.game = Game.create(new GameDefinition.Builder().build(), new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(1), 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.of(1), 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.COMPUTER, Team.of(2), 2, null))
                .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.NONE, 3, null))
                .addPlayer(new PlayerSlot(OBSERVER_SLOT, ControllerKind.OBSERVER, Team.of(1), 4, null))
                .build());
    }

    @Test
    void engine_selectors_should_name_the_participants_by_their_relation_to_the_current_player() {
        Player first = this.game.getPlayer(0);

        Assertions.assertEquals(List.of(0), this.select(PlayerSelector.CURRENT, first));
        Assertions.assertEquals(List.of(0, 1, 2), this.select(PlayerSelector.ALL, first));
        Assertions.assertEquals(List.of(1), this.select(PlayerSelector.ALLIES, first));
        Assertions.assertEquals(List.of(2), this.select(PlayerSelector.ENEMIES, first));
        Assertions.assertEquals(List.of(NEUTRAL_SLOT), this.select(PlayerSelector.NEUTRAL, first));

        this.game.getRelations().setRelation(first, this.game.getPlayer(1), PlayerRelation.ENEMY);

        Assertions.assertEquals(List.of(), this.select(PlayerSelector.ALLIES, first));
        Assertions.assertEquals(List.of(1, 2), this.select(PlayerSelector.ENEMIES, first), "the relation of the game at the time, not the team");
        Assertions.assertEquals(List.of(0), this.select(PlayerSelector.ALLIES, this.game.getPlayer(1)), "the other direction");
    }

    @Test
    void selectors_should_name_players_by_slot_and_team() {
        Player second = this.game.getPlayer(1);

        Assertions.assertEquals(List.of(NEUTRAL_SLOT), this.select(PlayerSelector.ofSlot(NEUTRAL_SLOT), second));
        Assertions.assertEquals(List.of(), this.select(PlayerSelector.ofSlot(MISSING_SLOT), second));
        Assertions.assertEquals(List.of(0, 1), this.select(PlayerSelector.ofTeam(Team.of(1)), second), "an observer is no participant of the team");
        Assertions.assertEquals(List.of(), this.select(PlayerSelector.ofTeam(Team.of(3)), second));
        Assertions.assertThrows(IllegalArgumentException.class, () -> PlayerSelector.ofSlot(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> PlayerSelector.ofTeam(Team.NONE));
    }

    @Test
    void selectors_that_look_at_the_current_player_should_name_nobody_without_one() {
        Assertions.assertEquals(List.of(), this.select(PlayerSelector.CURRENT, null));
        Assertions.assertEquals(List.of(), this.select(PlayerSelector.ALLIES, null));
        Assertions.assertEquals(List.of(), this.select(PlayerSelector.ENEMIES, null));
        Assertions.assertEquals(List.of(0, 1, 2), this.select(PlayerSelector.ALL, null));
        Assertions.assertNull(PlayerSelector.CURRENT.findFirst(new TriggerTestContext(this.game, null)));
    }

    @Test
    void find_first_should_return_the_first_player_a_game_selector_names() {
        PlayerSelector computers = (context, player) -> context.getGame().getPlayerSlots().get(player.getIndex()).getControllerKind() ==
                                                        ControllerKind.COMPUTER;

        Assertions.assertEquals(List.of(1, 2), this.select(computers, null));
        Assertions.assertSame(this.game.getPlayer(1), computers.findFirst(new TriggerTestContext(this.game, null)));
    }

    private @NotNull List<@NotNull Integer> select(@NotNull PlayerSelector selector, @Nullable Player currentPlayer) {
        TriggerContext context = new TriggerTestContext(this.game, currentPlayer);
        List<Integer> selected = new ArrayList<>();

        for (int index = 0; index < this.game.getPlayerCount(); index++) {
            if (selector.selects(context, this.game.getPlayer(index))) {
                selected.add(index);
            }
        }

        return selected;
    }
}

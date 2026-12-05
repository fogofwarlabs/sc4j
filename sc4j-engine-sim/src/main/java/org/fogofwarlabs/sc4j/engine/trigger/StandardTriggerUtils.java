package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.trigger.action.OutcomeAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.OpponentsDefeatedCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Creates the triggers of the usual skirmish victory rules for every player that is not neutral, from the engine conditions and actions: a player
 * without units, or without buildings, loses; a player whose opponents all lost wins.
 */
public final class StandardTriggerUtils {
    /**
     * Creates the triggers of an annihilation game: a player who has no unit left loses, and a player whose opponents all lost wins.
     *
     * @return the triggers, in run order
     */
    public static @NotNull List<@NotNull Trigger> createAnnihilation() {
        return create(null);
    }

    /**
     * Creates the triggers of an elimination game: a player who has no {@link UnitTag#STRUCTURE} left loses, and a player whose opponents all
     * lost wins.
     *
     * @return the triggers, in run order
     */
    public static @NotNull List<@NotNull Trigger> createElimination() {
        return create(UnitTag.STRUCTURE);
    }

    private static @NotNull List<@NotNull Trigger> create(@Nullable UnitTag counted) {
        Trigger defeat = new Trigger.Builder().forAllPlayers()
                                              .addCondition(new UnitCountCondition(new TriggerUnitFilter(PlayerSelector.CURRENT, null, counted, null),
                                                                                   Comparison.AT_MOST, 0))
                                              .addAction(new OutcomeAction(PlayerSelector.CURRENT, PlayerOutcome.DEFEAT))
                                              .build();
        Trigger victory = new Trigger.Builder().forAllPlayers()
                                               .addCondition(new OpponentsDefeatedCondition(PlayerSelector.CURRENT))
                                               .addAction(new OutcomeAction(PlayerSelector.CURRENT, PlayerOutcome.VICTORY))
                                               .build();

        return List.of(defeat, victory);
    }

    private StandardTriggerUtils() {
    }
}

package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn;
import org.fogofwarlabs.sc4j.engine.session.Participant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Predicts the commands of a remote participant for a tick whose input did not arrive yet. A wrong prediction causes a rollback that runs the
 * tick again with the arrived input. The default is {@link #NO_COMMANDS}.
 * <p>
 * Determinism contract: a prediction depends only on its arguments and changes nothing in the game.
 */
@FunctionalInterface
public interface InputPrediction {
    /**
     * Predicts that the participant gave no command.
     */
    @NotNull InputPrediction NO_COMMANDS = (participant, tick, latest, sink) -> {
    };
    /**
     * Predicts that the participant repeats the commands of its latest arrived input.
     */
    @NotNull InputPrediction REPEAT_LATEST = (participant, tick, latest, sink) -> {
        if (latest != null) {
            latest.submitTo(sink);
        }
    };

    /**
     * Predicts the commands of a participant that plays a player for a tick, in their order.
     *
     * @param participant the participant, never an observer
     * @param tick        the tick
     * @param latest      the participant's latest decoded input that arrived, or {@code null} if none arrived yet
     * @param sink        the sink of the predicted commands of the participant's player
     */
    void predict(@NotNull Participant participant, int tick, @Nullable CommandTurn latest, @NotNull CommandSink sink);
}

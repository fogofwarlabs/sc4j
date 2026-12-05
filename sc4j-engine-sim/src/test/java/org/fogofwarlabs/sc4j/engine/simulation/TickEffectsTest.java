package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the effect journal: an effect plays at the play step, not at its submission, and once even when its tick runs again; an effect a tick
 * that ran again no longer has is cancelled in submit order if it played and never plays otherwise; a confirmed tick's effects are forgotten;
 * a failing effect leaves the queue so that the next play step goes on; an effect of a tick that is not presented never plays, also when
 * the tick runs again presented, and is forgotten without a cancel; and a dropped effect never plays, while the cancels of played ones stay.
 */
final class TickEffectsTest {
    private static final int FIRST_TICK = 10;
    private static final int SECOND_TICK = 11;

    private static final @NotNull String SOURCE = "unit";
    private static final @NotNull String READY = "ready";
    private static final @NotNull String ATTACKED = "attacked";
    private static final @NotNull String HIT = "hit";

    /**
     * Logs when it plays and when it is cancelled.
     */
    private static final class LoggedEffect implements TickEffect {
        private final @NotNull List<@NotNull String> log;
        private final @NotNull String name;

        private LoggedEffect(@NotNull List<@NotNull String> log, @NotNull String name) {
            this.log  = log;
            this.name = name;
        }

        @Override
        public void play() {
            this.log.add("play " + this.name);
        }

        @Override
        public void cancel() {
            this.log.add("cancel " + this.name);
        }
    }

    @Test
    void submit_should_queue_an_effect_that_plays_at_the_play_step() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        Assertions.assertTrue(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready")));
        effects.endTick(FIRST_TICK);

        Assertions.assertEquals(List.of(), log, "the submission plays nothing");
        Assertions.assertEquals(1, effects.getQueuedCount());
        Assertions.assertEquals(1, effects.play());
        Assertions.assertEquals(List.of("play ready"), log);
        Assertions.assertEquals(0, effects.getQueuedCount());
        Assertions.assertEquals(0, effects.play(), "an effect plays once");
        Assertions.assertEquals(1, effects.getPlayedCount());
    }

    @Test
    void submit_should_skip_an_effect_that_a_tick_run_again_submits_again() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        Assertions.assertTrue(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "first")));
        effects.endTick(FIRST_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        Assertions.assertFalse(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "again")));
        effects.endTick(FIRST_TICK);
        effects.play();

        Assertions.assertEquals(List.of("play first"), log);
        Assertions.assertEquals(1, effects.getSkippedCount());
        Assertions.assertEquals(1, effects.getPendingCount());
    }

    @Test
    void end_tick_should_cancel_the_played_effects_a_tick_run_again_no_longer_has() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready"));
        effects.endTick(FIRST_TICK);
        effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        effects.submit(SECOND_TICK, SOURCE, HIT, new LoggedEffect(log, "hit"));
        effects.endTick(SECOND_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready again"));
        effects.endTick(FIRST_TICK);
        effects.endTick(SECOND_TICK);

        Assertions.assertEquals(List.of("play ready", "play attacked", "play hit"), log, "the cancels wait for the play step");

        effects.play();

        Assertions.assertEquals(List.of("play ready", "play attacked", "play hit", "cancel attacked", "cancel hit"), log, "in submit order");
        Assertions.assertEquals(2, effects.getCancelledCount());
        Assertions.assertEquals(1, effects.getPendingCount());
    }

    @Test
    void end_tick_should_drop_an_effect_that_did_not_play_before_its_tick_ran_again() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready"));
        effects.submit(FIRST_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        effects.endTick(FIRST_TICK);
        effects.rollback(FIRST_TICK);
        Assertions.assertFalse(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready again")));
        effects.endTick(FIRST_TICK);

        Assertions.assertEquals(1, effects.play());
        Assertions.assertEquals(List.of("play ready"), log, "the dropped effect neither plays nor is cancelled");
        Assertions.assertEquals(1, effects.getDroppedCount());
        Assertions.assertEquals(0, effects.getCancelledCount());
    }

    @Test
    void confirm_should_forget_the_effects_of_confirmed_ticks() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready"));
        effects.submit(SECOND_TICK, SOURCE, READY, new LoggedEffect(log, "next"));
        effects.confirm(SECOND_TICK);
        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "late"));
        effects.play();

        Assertions.assertEquals(List.of("play ready", "play next", "play late"), log, "a confirmed effect that did not play yet still plays");
        Assertions.assertEquals(1, effects.getPendingCount());
        Assertions.assertEquals(SECOND_TICK, effects.getConfirmedTicks());
    }

    @Test
    void submit_should_neither_queue_nor_play_an_effect_of_a_tick_that_is_not_presented() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.setPresenting(false);

        Assertions.assertFalse(effects.isPresenting());
        Assertions.assertFalse(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "muted")));
        Assertions.assertFalse(effects.submit(TickEffects.SETUP_TICK, SOURCE, READY, new LoggedEffect(log, "muted setup")));
        effects.endTick(FIRST_TICK);

        Assertions.assertEquals(0, effects.getQueuedCount());
        Assertions.assertEquals(1, effects.getPendingCount(), "the journal keeps the key while a restore may reach the tick");

        effects.setPresenting(true);
        effects.rollback(FIRST_TICK);

        Assertions.assertFalse(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "again")));
        effects.endTick(FIRST_TICK);

        Assertions.assertEquals(0, effects.play(), "a run again of the tick skips the effect as a duplicate");
        Assertions.assertEquals(List.of(), log);
        Assertions.assertEquals(1, effects.getSkippedCount());
    }

    @Test
    void end_tick_should_forget_without_a_cancel_an_effect_of_a_tick_that_was_not_presented() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready"));
        effects.endTick(FIRST_TICK);
        effects.play();
        effects.setPresenting(false);
        effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        effects.endTick(SECOND_TICK);
        effects.rollback(FIRST_TICK);
        effects.endTick(FIRST_TICK);
        effects.endTick(SECOND_TICK);

        Assertions.assertEquals(0, effects.getPendingCount());
        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(List.of("play ready", "cancel ready"), log, "the played effect is cancelled, the muted one is only forgotten");
        Assertions.assertEquals(1, effects.getCancelledCount());
        Assertions.assertEquals(0, effects.getDroppedCount());
    }

    @Test
    void drop_queued_should_drop_the_effects_that_did_not_play_and_keep_the_cancels_of_the_played_ones() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready"));
        effects.endTick(FIRST_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        effects.endTick(FIRST_TICK);
        effects.submit(TickEffects.SETUP_TICK, SOURCE, HIT, new LoggedEffect(log, "setup"));
        effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        effects.endTick(SECOND_TICK);

        Assertions.assertEquals(2, effects.dropQueued());
        Assertions.assertEquals(1, effects.getQueuedCount(), "the cancel of the played effect stays queued");
        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(List.of("play ready", "cancel ready"), log);

        effects.rollback(SECOND_TICK);

        Assertions.assertFalse(effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "again")), "the dropped effect keeps its key");
        effects.endTick(SECOND_TICK);
        effects.rollback(SECOND_TICK);
        effects.endTick(SECOND_TICK);

        Assertions.assertEquals(0, effects.play(), "a run again without the dropped effect forgets it without a cancel");
        Assertions.assertEquals(List.of("play ready", "cancel ready"), log);
        Assertions.assertEquals(0, effects.getPendingCount());
        Assertions.assertEquals(2, effects.getDroppedCount());
    }

    @Test
    void play_should_go_on_after_an_effect_that_failed_at_the_previous_step() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, READY, () -> {
            throw Exceptions.newIllegalStateException("The effect fails.");
        });
        effects.submit(FIRST_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));

        Assertions.assertThrows(IllegalStateException.class, effects::play);
        Assertions.assertEquals(1, effects.getQueuedCount(), "the failed effect left the queue");
        Assertions.assertEquals(1, effects.play());
        Assertions.assertEquals(List.of("play attacked"), log);
    }
}

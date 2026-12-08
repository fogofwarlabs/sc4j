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
 * the tick runs again presented, and is forgotten without a cancel; a dropped effect never plays, while the cancels of played ones stay; a
 * confirmed-only effect plays once its tick is confirmed and never if a run again drops it; and a long effect that a run again moves to a later tick within its match window keeps playing, also when the tick is past the frontier,
 * while an unmatched one is cancelled once the re-simulation passed the frontier and the window.
 */
final class TickEffectsTest {
    private static final int FIRST_TICK = 10;
    private static final int SECOND_TICK = 11;
    private static final int THIRD_TICK = 12;
    private static final int PAST_FRONTIER_TICK = 13;
    private static final int MATCH_WINDOW = 4;
    private static final int WINDOW_END_TICK = FIRST_TICK + MATCH_WINDOW;

    private static final @NotNull String SOURCE = "unit";
    private static final @NotNull String READY = "ready";
    private static final @NotNull String ATTACKED = "attacked";
    private static final @NotNull String HIT = "hit";
    private static final @NotNull String OUTCOME = "outcome";
    private static final @NotNull String MUSIC = "music";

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

    private int frontierTick;

    /**
     * Ends a run of a tick as the simulation does: the first run of a tick moves the frontier past it.
     */
    private void endTick(@NotNull TickEffects effects, int tick) {
        this.frontierTick = Math.max(this.frontierTick, tick + 1);

        effects.endTick(tick, this.frontierTick);
    }

    @Test
    void submit_should_queue_an_effect_that_plays_at_the_play_step() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        Assertions.assertTrue(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready")));
        this.endTick(effects, FIRST_TICK);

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
        this.endTick(effects, FIRST_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        Assertions.assertFalse(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "again")));
        this.endTick(effects, FIRST_TICK);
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
        this.endTick(effects, FIRST_TICK);
        effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        effects.submit(SECOND_TICK, SOURCE, HIT, new LoggedEffect(log, "hit"));
        this.endTick(effects, SECOND_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready again"));
        this.endTick(effects, FIRST_TICK);
        this.endTick(effects, SECOND_TICK);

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
        this.endTick(effects, FIRST_TICK);
        effects.rollback(FIRST_TICK);
        Assertions.assertFalse(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready again")));
        this.endTick(effects, FIRST_TICK);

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
        this.endTick(effects, FIRST_TICK);

        Assertions.assertEquals(0, effects.getQueuedCount());
        Assertions.assertEquals(1, effects.getPendingCount(), "the journal keeps the key while a restore may reach the tick");

        effects.setPresenting(true);
        effects.rollback(FIRST_TICK);

        Assertions.assertFalse(effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "again")));
        this.endTick(effects, FIRST_TICK);

        Assertions.assertEquals(0, effects.play(), "a run again of the tick skips the effect as a duplicate");
        Assertions.assertEquals(List.of(), log);
        Assertions.assertEquals(1, effects.getSkippedCount());
    }

    @Test
    void end_tick_should_forget_without_a_cancel_an_effect_of_a_tick_that_was_not_presented() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, READY, new LoggedEffect(log, "ready"));
        this.endTick(effects, FIRST_TICK);
        effects.play();
        effects.setPresenting(false);
        effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        this.endTick(effects, SECOND_TICK);
        effects.rollback(FIRST_TICK);
        this.endTick(effects, FIRST_TICK);
        this.endTick(effects, SECOND_TICK);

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
        this.endTick(effects, FIRST_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        this.endTick(effects, FIRST_TICK);
        effects.submit(TickEffects.SETUP_TICK, SOURCE, HIT, new LoggedEffect(log, "setup"));
        effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "attacked"));
        this.endTick(effects, SECOND_TICK);

        Assertions.assertEquals(2, effects.dropQueued());
        Assertions.assertEquals(1, effects.getQueuedCount(), "the cancel of the played effect stays queued");
        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(List.of("play ready", "cancel ready"), log);

        effects.rollback(SECOND_TICK);

        Assertions.assertFalse(effects.submit(SECOND_TICK, SOURCE, ATTACKED, new LoggedEffect(log, "again")), "the dropped effect keeps its key");
        this.endTick(effects, SECOND_TICK);
        effects.rollback(SECOND_TICK);
        this.endTick(effects, SECOND_TICK);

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

    @Test
    void confirmed_effect_plays_once_its_tick_is_confirmed() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        Assertions.assertTrue(effects.submitConfirmed(FIRST_TICK, SOURCE, OUTCOME, new LoggedEffect(log, "outcome")));
        this.endTick(effects, FIRST_TICK);

        Assertions.assertEquals(0, effects.getQueuedCount());
        Assertions.assertEquals(0, effects.play(), "an effect of a tick that is not confirmed waits");

        effects.rollback(FIRST_TICK);

        Assertions.assertFalse(effects.submitConfirmed(FIRST_TICK, SOURCE, OUTCOME, new LoggedEffect(log, "again")));
        this.endTick(effects, FIRST_TICK);
        effects.confirm(SECOND_TICK);

        Assertions.assertEquals(1, effects.play());
        Assertions.assertEquals(List.of("play outcome"), log, "the confirmed effect plays once");
        Assertions.assertEquals(0, effects.play());

        Assertions.assertTrue(effects.submitConfirmed(FIRST_TICK, SOURCE, OUTCOME, new LoggedEffect(log, "late")));
        Assertions.assertEquals(1, effects.getQueuedCount(), "an effect of a confirmed tick is queued at once");
    }

    @Test
    void confirmed_effect_that_a_rerun_drops_never_plays() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submitConfirmed(FIRST_TICK, SOURCE, OUTCOME, new LoggedEffect(log, "outcome"));
        this.endTick(effects, FIRST_TICK);
        effects.rollback(FIRST_TICK);
        this.endTick(effects, FIRST_TICK);
        effects.confirm(SECOND_TICK);

        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(List.of(), log, "the dropped effect neither plays nor is cancelled");
        Assertions.assertEquals(1, effects.getDroppedCount());
        Assertions.assertEquals(0, effects.getPendingCount());
    }

    @Test
    void moved_long_effect_keeps_playing_within_the_resimulation() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, MUSIC, new LoggedEffect(log, "music"), MATCH_WINDOW);
        this.endTick(effects, FIRST_TICK);
        this.endTick(effects, SECOND_TICK);
        this.endTick(effects, THIRD_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        this.endTick(effects, FIRST_TICK);

        Assertions.assertEquals(1, effects.getWaitingCount(), "the vanished effect waits for the frontier");
        Assertions.assertFalse(effects.submit(SECOND_TICK, SOURCE, MUSIC, new LoggedEffect(log, "moved"), MATCH_WINDOW));

        this.endTick(effects, SECOND_TICK);
        this.endTick(effects, THIRD_TICK);

        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(List.of("play music"), log, "the moved effect goes on, neither cancelled nor started again");
        Assertions.assertEquals(1, effects.getTakenOverCount());
        Assertions.assertEquals(0, effects.getWaitingCount());
        Assertions.assertEquals(1, effects.getPendingCount(), "the moved effect is kept as an effect of its new tick");
    }

    @Test
    void unmatched_long_effect_is_cancelled_once_the_frontier_and_its_window_passed() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, MUSIC, new LoggedEffect(log, "music"), MATCH_WINDOW);
        this.endTick(effects, FIRST_TICK);
        this.endTick(effects, SECOND_TICK);
        this.endTick(effects, THIRD_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        this.endTick(effects, FIRST_TICK);
        this.endTick(effects, SECOND_TICK);

        Assertions.assertEquals(0, effects.getQueuedCount(), "the vanished effect waits before the frontier");

        this.endTick(effects, THIRD_TICK);
        this.endTick(effects, PAST_FRONTIER_TICK);

        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(1, effects.getWaitingCount(), "the vanished effect waits past the frontier until its window ends");

        this.endTick(effects, WINDOW_END_TICK);

        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(List.of("play music", "cancel music"), log);
        Assertions.assertEquals(0, effects.getWaitingCount());
        Assertions.assertEquals(1, effects.getCancelledCount());

        effects.submit(WINDOW_END_TICK + 1, SOURCE, MUSIC, new LoggedEffect(log, "late"), MATCH_WINDOW);
        effects.play();

        Assertions.assertEquals(List.of("play music", "cancel music", "play late"), log, "past its window the effect starts again");
    }

    @Test
    void long_effect_moved_past_the_frontier_keeps_playing() {
        TickEffects effects = new TickEffects();
        List<String> log = new ArrayList<>();

        effects.submit(FIRST_TICK, SOURCE, MUSIC, new LoggedEffect(log, "music"), MATCH_WINDOW);
        this.endTick(effects, FIRST_TICK);
        this.endTick(effects, SECOND_TICK);
        this.endTick(effects, THIRD_TICK);
        effects.play();
        effects.rollback(FIRST_TICK);
        this.endTick(effects, FIRST_TICK);
        this.endTick(effects, SECOND_TICK);
        this.endTick(effects, THIRD_TICK);

        Assertions.assertEquals(1, effects.getWaitingCount(), "the re-simulation reached the frontier within the window");
        Assertions.assertFalse(effects.submit(PAST_FRONTIER_TICK, SOURCE, MUSIC, new LoggedEffect(log, "moved"), MATCH_WINDOW));

        this.endTick(effects, PAST_FRONTIER_TICK);
        this.endTick(effects, WINDOW_END_TICK);

        Assertions.assertEquals(0, effects.play());
        Assertions.assertEquals(List.of("play music"), log, "the effect moved past the frontier goes on, neither cancelled nor started again");
        Assertions.assertEquals(1, effects.getTakenOverCount());
        Assertions.assertEquals(0, effects.getWaitingCount());
        Assertions.assertEquals(1, effects.getPendingCount(), "the moved effect is kept as an effect of its new tick");
    }
}

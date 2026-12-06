package org.fogofwarlabs.sc4j.demo.game;

import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffect;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer;
import org.fogofwarlabs.sc4j.engine.client.audio.*;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the death sound of a demo game's worker under a rollback, played through the engine's sound effect listener on the engine's sound
 * channels: a death that the run again of its tick no longer has stops its sound while at least the minimum of it is left, and lets a shorter
 * rest finish; the run again plays no death and keeps the worker.
 */
final class DemoSoundEffectTest {
    private static final long SEED = 20261206L;
    private static final int START_TICKS = 24;
    private static final int MOST_DEATH_TICKS = 8;
    private static final int CHANNELS = 4;
    private static final long TICK_NANOS = DemoRules.TICK_MILLISECONDS * 1_000_000L;

    private static final @NotNull String DEATH = "death";
    private static final @NotNull String WORKER = "tiller";

    /**
     * Plays the demo pack's death sound on sound channels of the test's mixer for each death the game raises, and keeps each playing sound;
     * it plays no other sound.
     */
    private static final class DeathPlayer implements SoundPlayer {
        private final @NotNull SoundChannels channels;
        private final @NotNull AudioBuffer buffer;
        private final @NotNull SoundCue cue;

        private final @NotNull List<@NotNull PlayingSound> deaths;

        private DeathPlayer(@NotNull DemoGameScenario scenario, @NotNull AudioMixer mixer) throws IOException {
            this.channels = mixer.createChannels(mixer.getMasterBus(), CHANNELS, new OldestChannelPolicy());
            this.buffer   = mixer.createBuffer(scenario.getContent().getPack().load(ResourceTypes.SOUND, ResourceKey.of(DEATH)));
            this.cue      = SoundCue.of(0);

            this.deaths = new ArrayList<>();
        }

        private @NotNull PlayingSound requireDeath() {
            Assertions.assertEquals(1, this.deaths.size(), "one death sound played");

            return this.deaths.getFirst();
        }

        @Override
        public void play(@NotNull SoundEffect effect) {
            this.start(effect);
        }

        @Override
        public @Nullable SoundPlayback start(@NotNull SoundEffect effect) {
            if (!effect.getSound().getId().getName().equals(DEATH)) {
                return null;
            }

            PlayingSound sound = this.channels.play(this.cue, this.buffer, false, 1.0f, 0.0f);

            Assertions.assertNotNull(sound, "a channel takes the death sound");
            this.deaths.add(sound);

            return sound;
        }
    }

    /**
     * Runs the start of the game, then a tick that kills the worker and the ticks up to its death sound, each tick after one tick's time on the
     * audio clock and followed by the journal's play step, and returns the tick of the kill.
     */
    private static int killWorker(@NotNull Timeline timeline, @NotNull DeathPlayer player, @NotNull Unit worker, long @NotNull [] time) {
        TickInputs kill = (game, tick, sink) -> {
            CombatSystem combat = game.getSystem(CombatSystem.KEY);

            combat.dealDamage(worker, combat.getHitPoints(worker), null);
        };

        timeline.getSimulation().addTickListener(new SoundEffectListener(timeline.getSimulation().getEffects(), player));

        for (int tick = 0; tick < START_TICKS; tick++) {
            advance(timeline, TickInputs.NONE, time);
        }

        Assertions.assertEquals(List.of(), player.deaths, "no unit dies before the kill");

        int killTick = timeline.getPresentTick();

        advance(timeline, kill, time);

        for (int tick = 0; tick < MOST_DEATH_TICKS && player.deaths.isEmpty(); tick++) {
            advance(timeline, TickInputs.NONE, time);
        }

        Assertions.assertEquals(1, player.deaths.size(), "the worker's death sound plays");

        return killTick;
    }

    private static void advance(@NotNull Timeline timeline, @NotNull TickInputs inputs, long @NotNull [] time) {
        time[0] += TICK_NANOS;
        timeline.advance(inputs);
        timeline.getSimulation().getEffects().play();
    }

    /**
     * Runs the tick of the kill again without it and the ticks after it up to the present, followed by the journal's play step.
     */
    private static void rollBack(@NotNull Timeline timeline, @NotNull DeathPlayer player, @NotNull Unit worker, int killTick) {
        timeline.setInputs(killTick, TickInputs.NONE);

        Assertions.assertTrue(timeline.resimulate(timeline.getPresentTick() - killTick), "the run again reaches the present");
        Assertions.assertEquals(0, timeline.getSimulation().getEffects().play(), "the run again plays no new sound");
        Assertions.assertEquals(1, timeline.getSimulation().getEffects().getCancelledCount(), "the death sound is cancelled");
        Assertions.assertEquals(1, player.deaths.size(), "the run again plays no death");
        Assertions.assertEquals(UnitLifecycleState.COMPLETE, worker.getLifecycleState(), "the run again keeps the worker");
    }

    private static @NotNull Unit requireWorker(@NotNull Game game) {
        Unit worker = DemoGameScenario.findUnit(game, game.getPlayer(DemoGames.FIRST_SLOT), WORKER);

        Assertions.assertNotNull(worker, "the first player starts with workers");

        return worker;
    }

    @Test
    void a_death_the_run_again_no_longer_has_stops_its_sound_while_enough_of_it_is_left() throws IOException {
        long[] time = {0L};

        try (DemoGameScenario scenario = new DemoGameScenario(); AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            Timeline timeline = new Timeline(scenario.getGames().createGame(scenario.createSetup(SEED)));
            DeathPlayer player = new DeathPlayer(scenario, mixer);
            Unit worker = requireWorker(timeline.getSimulation().getGame());
            int killTick = killWorker(timeline, player, worker, time);
            PlayingSound death = player.requireDeath();

            time[0] += TICK_NANOS;

            Assertions.assertTrue(death.getRemainingNanos() >= SoundPlayback.MINIMUM_STOPPED_REMAINDER_NANOS, "enough of the death sound is left");

            rollBack(timeline, player, worker, killTick);

            Assertions.assertFalse(death.isPlaying(), "the cancel stops the death sound");
        }
    }

    @Test
    void a_death_the_run_again_no_longer_has_lets_a_shorter_rest_of_its_sound_finish() throws IOException {
        long[] time = {0L};

        try (DemoGameScenario scenario = new DemoGameScenario(); AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> time[0]))) {
            Timeline timeline = new Timeline(scenario.getGames().createGame(scenario.createSetup(SEED)));
            DeathPlayer player = new DeathPlayer(scenario, mixer);
            Unit worker = requireWorker(timeline.getSimulation().getGame());
            int killTick = killWorker(timeline, player, worker, time);
            PlayingSound death = player.requireDeath();

            time[0] += death.getRemainingNanos() - SoundPlayback.MINIMUM_STOPPED_REMAINDER_NANOS + 1;
            rollBack(timeline, player, worker, killTick);

            Assertions.assertTrue(death.isPlaying(), "the shorter rest of the death sound finishes");

            time[0] += SoundPlayback.MINIMUM_STOPPED_REMAINDER_NANOS;

            Assertions.assertFalse(death.isPlaying(), "the death sound ends with its samples");
        }
    }
}

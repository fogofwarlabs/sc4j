package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.animation.instruction.PlaySound;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.PositionedEntity;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Tests the sound effect listener: it submits each sound of a tick with its source entity and its occurrence to the simulation's effect journal,
 * which plays it once also when a restore runs the tick again, stops the playback the player returned for a sound the run again no longer has
 * while at least the listener's minimum of it is left and lets a shorter rest finish, plays equal sounds of one source, or equal sounds without a source, in one tick each, hands the player the values taken when the sound was
 * raised, submits the sounds of a setup tick for the next play step, clears the sounds after each tick and on a restore, takes the sound effects
 * a game without animation system registers as its system, refuses a game whose sound effects system is not its animation sound service, and
 * plays no sound of a tick the client does not present.
 */
final class SoundEffectListenerTest {
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int SOURCE_INDEX = 1;
    private static final int UNIT_X = 10;
    private static final int UNIT_Y = 20;
    private static final int MOVED_X = 30;
    private static final int WAIT_TICKS = 5;
    private static final int POSITION_CLICKS = 2;
    private static final long MINIMUM_REMAINDER_NANOS = 400_000_000L;
    private static final long SHORT_REST_NANOS = MINIMUM_REMAINDER_NANOS - 1L;
    private static final @NotNull SoundType CLICK = new SoundType(ContentId.of("test", "click"));
    private static final @NotNull String CLICK_AT_UNIT = "click " + UNIT_X + " " + UNIT_Y;

    /**
     * Raises a click at one source in every tick, as the animation interpreter of a game without the engine animation system does through the
     * sound effects the game registers as its system.
     */
    private static final class OwnInterpreter implements TickPhase, Animated {
        private final @NotNull Unit source;

        private OwnInterpreter(@NotNull Unit source) {
            this.source = source;
        }

        @Override
        public @NotNull Entity getEntity() {
            return this.source;
        }

        @Override
        public @Nullable VisualType getVisualType() {
            return null;
        }

        @Override
        public int getFrame() {
            return 0;
        }

        @Override
        public void showFrame(int frame) {
        }

        @Override
        public void run(@NotNull Game game) {
            game.getSystem(SoundEffects.KEY).playSound(this, CLICK);
        }
    }

    /**
     * Plays equal clicks without a source entity at one position in every tick, as the sound effects a game registers as its system do for a
     * sound at a map position.
     */
    private static final class PositionSounds implements SoundEffects, TickPhase {
        private int count;

        private PositionSounds() {
            this.count = 0;
        }

        @Override
        public int getCount() {
            return this.count;
        }

        @Override
        public @Nullable Entity getSource(int index) {
            Objects.checkIndex(index, this.count);

            return null;
        }

        @Override
        public @NotNull SoundType getSound(int index) {
            Objects.checkIndex(index, this.count);

            return CLICK;
        }

        @Override
        public int getX(int index) {
            Objects.checkIndex(index, this.count);

            return UNIT_X;
        }

        @Override
        public int getY(int index) {
            Objects.checkIndex(index, this.count);

            return UNIT_Y;
        }

        @Override
        public void playSound(@NotNull Animated animated, @NotNull SoundType sound) {
            Assertions.fail("no animation plays " + sound);
        }

        @Override
        public void clear() {
            this.count = 0;
        }

        @Override
        public void run(@NotNull Game game) {
            this.count = POSITION_CLICKS;
        }
    }

    /**
     * Has a fixed time left until it is stopped and logs its stop.
     */
    private static final class LoggedPlayback implements SoundPlayback {
        private final @NotNull List<@NotNull String> log;
        private final @NotNull String sound;
        private final long remainingNanos;

        private boolean stopped;

        private LoggedPlayback(@NotNull List<@NotNull String> log, @NotNull String sound, long remainingNanos) {
            this.log            = log;
            this.sound          = sound;
            this.remainingNanos = remainingNanos;

            this.stopped = false;
        }

        @Override
        public long getRemainingNanos() {
            return this.stopped ? 0L : this.remainingNanos;
        }

        @Override
        public void stop() {
            this.stopped = true;
            this.log.add("stop " + this.sound);
        }
    }

    /**
     * Starts each sound with a playback of a fixed time left and logs the sounds it plays.
     */
    private static final class StoppablePlayer implements SoundPlayer {
        private final @NotNull List<@NotNull String> log;
        private final long remainingNanos;

        private StoppablePlayer(@NotNull List<@NotNull String> log, long remainingNanos) {
            this.log            = log;
            this.remainingNanos = remainingNanos;
        }

        @Override
        public @NotNull SoundPlayback play(@NotNull SoundEffect effect) {
            String sound = describe(effect);

            this.log.add("play " + sound);

            return new LoggedPlayback(this.log, sound, this.remainingNanos);
        }
    }

    /**
     * Creates a player whose sounds cannot be stopped from an action that takes each sound.
     */
    private static @NotNull SoundPlayer playing(@NotNull Consumer<@NotNull SoundEffect> action) {
        return effect -> {
            action.accept(effect);

            return null;
        };
    }

    private static @NotNull Game createOwnInterpreterGame(@NotNull Unit source) {
        GameDefinition definition = new GameDefinition.Builder().useSystem(SoundEffects.KEY, context -> new StandardSoundEffects())
                                                                .addTickPhase(new OwnInterpreter(source))
                                                                .build();

        return Game.create(definition, createSetup());
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null)).build();
    }

    private static @NotNull AnimationSystem createAnimationSystem(@NotNull SoundEffects sounds) {
        return new StandardAnimationSystem.Builder().setServices(new AnimationServices.Builder().add(SoundEffects.class, sounds).build()).build();
    }

    private static @NotNull AnimationScenario createScenario(@NotNull StandardSoundEffects sounds, @NotNull PhaseSchedule schedule) {
        return createScenario(sounds, List.of(new PlaySound(CLICK), new Wait(WAIT_TICKS), End.INSTANCE), schedule);
    }

    private static @NotNull AnimationScenario createScenario(@NotNull StandardSoundEffects sounds,
                                                             @NotNull List<@NotNull AnimationInstruction> instructions,
                                                             @NotNull PhaseSchedule schedule) {
        AnimationProgram program = AnimationScenario.createProgram(instructions);
        AnimationServices services = new AnimationServices.Builder().add(SoundEffects.class, sounds).build();
        StandardAnimationSystem.Builder animations = new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
                                                                                          .setServices(services)
                                                                                          .setCallStackCapacity(CALL_STACK_CAPACITY);

        return new AnimationScenario(program, animations, schedule);
    }

    private static @NotNull String describe(@NotNull SoundEffect effect) {
        return effect.getSound().getId().getName() + " " + effect.getX() + " " + effect.getY();
    }

    @Test
    void on_tick_should_submit_each_sound_once_when_a_restore_runs_the_tick_again() throws IOException {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> played = new ArrayList<>();
        List<Entity> sources = new ArrayList<>();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        Unit unit = scenario.spawnUnit(UNIT_X, UNIT_Y);

        simulation.addTickListener(new SoundEffectListener(journal, playing(effect -> {
            sources.add(effect.getSource());
            played.add(describe(effect));
        })));
        snapshot.capture(scenario.getGame(), true);
        simulation.tick();

        Assertions.assertEquals(List.of(), played, "the sound waits for the play step");

        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT), played);
        Assertions.assertEquals(List.of(unit), sources, "the player gets the entity whose animation made the sound");
        Assertions.assertEquals(0, sounds.getCount());

        simulation.restore(snapshot, false);
        simulation.tick();
        simulation.tick();
        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT), played);
        Assertions.assertEquals(1, journal.getPlayedCount());
        Assertions.assertEquals(1, journal.getSkippedCount());
        Assertions.assertEquals(0, journal.getCancelledCount());
        Assertions.assertEquals(0, sounds.getCount());
    }

    @Test
    void on_tick_should_cancel_the_playback_of_a_sound_the_run_again_of_its_tick_no_longer_has() throws IOException {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> log = new ArrayList<>();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        StoppablePlayer player = new StoppablePlayer(log, SoundEffectListener.DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS);

        simulation.addTickListener(new SoundEffectListener(journal, player));
        snapshot.capture(scenario.getGame(), true);
        scenario.spawnUnit(UNIT_X, UNIT_Y);
        simulation.tick();
        journal.play();

        Assertions.assertEquals(List.of("play " + CLICK_AT_UNIT), log);

        simulation.restore(snapshot, false);
        simulation.tick();

        Assertions.assertEquals(List.of("play " + CLICK_AT_UNIT), log, "the cancel waits for the play step");
        Assertions.assertEquals(0, journal.play());
        Assertions.assertEquals(List.of("play " + CLICK_AT_UNIT, "stop " + CLICK_AT_UNIT), log, "the run again without the unit stops its sound");
        Assertions.assertEquals(1, journal.getCancelledCount());
    }

    @Test
    void on_tick_should_let_a_rest_shorter_than_the_minimum_finish() throws IOException {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> log = new ArrayList<>();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        SoundEffectListener listener = new SoundEffectListener(journal, new StoppablePlayer(log, SHORT_REST_NANOS), MINIMUM_REMAINDER_NANOS);

        simulation.addTickListener(listener);
        snapshot.capture(scenario.getGame(), true);
        scenario.spawnUnit(UNIT_X, UNIT_Y);
        simulation.tick();
        journal.play();
        simulation.restore(snapshot, false);
        simulation.tick();

        Assertions.assertEquals(MINIMUM_REMAINDER_NANOS, listener.getMinimumStoppedRemainderNanos());
        Assertions.assertEquals(0, journal.play());
        Assertions.assertEquals(1, journal.getCancelledCount(), "the run again without the unit cancels its sound");
        Assertions.assertEquals(List.of("play " + CLICK_AT_UNIT), log, "a rest shorter than the minimum finishes");
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SoundEffectListener(journal, playing(effect -> {
        }), -1L));
    }

    @Test
    void on_tick_should_play_equal_sounds_of_one_source_in_one_tick_once_each_across_a_restore() throws IOException {
        StandardSoundEffects sounds = new StandardSoundEffects();
        List<AnimationInstruction> instructions = List.of(new PlaySound(CLICK), new PlaySound(CLICK), new Wait(WAIT_TICKS), End.INSTANCE);
        AnimationScenario scenario = createScenario(sounds, instructions, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> played = new ArrayList<>();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        scenario.spawnUnit(UNIT_X, UNIT_Y);
        simulation.addTickListener(new SoundEffectListener(journal, playing(effect -> played.add(describe(effect)))));
        snapshot.capture(scenario.getGame(), true);
        simulation.tick();
        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT, CLICK_AT_UNIT), played, "both sounds of the tick play");

        simulation.restore(snapshot, false);
        simulation.tick();
        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT, CLICK_AT_UNIT), played, "the tick that runs again plays neither sound twice");
        Assertions.assertEquals(2, journal.getPlayedCount());
        Assertions.assertEquals(2, journal.getSkippedCount());
        Assertions.assertEquals(0, journal.getCancelledCount());
    }

    @Test
    void on_tick_should_play_equal_sounds_without_a_source_in_one_tick_once_each_across_a_restore() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(SoundEffects.KEY, context -> new PositionSounds())
                                                                .addTickPhase(SoundEffects.KEY)
                                                                .build();
        Timeline timeline = new Timeline(Game.create(definition, createSetup()));
        TickEffects journal = timeline.getSimulation().getEffects();
        List<String> played = new ArrayList<>();
        List<Entity> sources = new ArrayList<>();

        timeline.getSimulation().addTickListener(new SoundEffectListener(journal, playing(effect -> {
            sources.add(effect.getSource());
            played.add(describe(effect));
        })));
        timeline.advance(TickInputs.NONE);
        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT, CLICK_AT_UNIT), played, "both sounds of the tick play");
        Assertions.assertEquals(Collections.nCopies(POSITION_CLICKS, null), sources, "the player gets no source entity");

        timeline.setInputs(0, TickInputs.NONE);

        Assertions.assertTrue(timeline.resimulate(1), "the timeline restores the tick and runs it again");

        journal.play();

        Assertions.assertEquals(List.of(CLICK_AT_UNIT, CLICK_AT_UNIT), played, "the tick that runs again plays neither sound twice");
        Assertions.assertEquals(1, timeline.getRestoreCount());
        Assertions.assertEquals(POSITION_CLICKS, journal.getPlayedCount());
        Assertions.assertEquals(POSITION_CLICKS, journal.getSkippedCount());
        Assertions.assertEquals(0, journal.getCancelledCount());
    }

    @Test
    void on_tick_should_hand_the_player_the_values_taken_when_the_sound_was_raised() {
        SoundValueTaker taker = (game, animated, sound) -> sound.getId().getName() + " voice " +
                                                           ((PositionedEntity) animated.getEntity()).getPositionX();
        StandardSoundEffects sounds = new StandardSoundEffects(taker);
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        List<String> voices = new ArrayList<>();
        Unit unit = scenario.spawnUnit(UNIT_X, UNIT_Y);

        simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), playing(effect -> voices.add(effect.requireValues(String.class)))));
        simulation.tick();
        unit.setPosition(MOVED_X, UNIT_Y);
        simulation.getEffects().play();

        Assertions.assertEquals(List.of("click voice " + UNIT_X), voices, "the values are those of the sound's tick");
    }

    @Test
    void on_setup_tick_should_submit_the_sounds_of_the_setup_tick_for_the_next_play_step() {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING_AND_SETUP);
        Simulation simulation = new Simulation(scenario.getGame());
        TickEffects journal = simulation.getEffects();
        List<String> played = new ArrayList<>();
        List<Entity> sources = new ArrayList<>();
        Unit unit = scenario.spawnUnit(UNIT_X, UNIT_Y);

        simulation.addTickListener(new SoundEffectListener(journal, playing(effect -> {
            sources.add(effect.getSource());
            played.add(describe(effect));
        })));
        simulation.setupTick();

        Assertions.assertEquals(List.of(), played, "the sound waits for the play step");
        Assertions.assertEquals(0, sounds.getCount());
        Assertions.assertEquals(0, journal.getPendingCount(), "the sound of a setup tick is final");
        Assertions.assertEquals(1, journal.play());
        Assertions.assertEquals(List.of(CLICK_AT_UNIT), played);
        Assertions.assertEquals(List.of(unit), sources);

        simulation.tick();

        Assertions.assertEquals(0, journal.play(), "the animation waits in the first tick");
        Assertions.assertEquals(0, journal.getSkippedCount());
    }

    @Test
    void on_restore_should_clear_the_sounds_of_the_rolled_back_tick() {
        StandardSoundEffects sounds = new StandardSoundEffects();
        AnimationScenario scenario = createScenario(sounds, PhaseSchedule.RUNNING);
        Simulation simulation = new Simulation(scenario.getGame());
        SoundEffectListener listener = new SoundEffectListener(simulation.getEffects(), effect -> Assertions.fail("played " + effect));

        scenario.spawnUnit(UNIT_X, UNIT_Y);
        simulation.tick();

        Assertions.assertEquals(1, sounds.getCount());

        listener.onRestore(scenario.getGame(), 0);

        Assertions.assertEquals(0, sounds.getCount());
    }

    @Test
    void on_tick_should_submit_the_sounds_of_a_game_that_registers_its_sound_effects_as_its_system() {
        Unit source = new Unit(SOURCE_INDEX);
        Game game = createOwnInterpreterGame(source);
        SoundEffects sounds = game.getSystem(SoundEffects.KEY);
        Simulation simulation = new Simulation(game);
        List<String> played = new ArrayList<>();
        List<Entity> sources = new ArrayList<>();

        source.setPosition(UNIT_X, UNIT_Y);
        simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), playing(effect -> {
            sources.add(effect.getSource());
            played.add(describe(effect));
        })));
        simulation.tick();

        Assertions.assertFalse(game.hasSystem(AnimationSystem.KEY), "the game runs its own interpreter");
        Assertions.assertEquals(1, simulation.getEffects().play());
        Assertions.assertEquals(List.of(CLICK_AT_UNIT), played);
        Assertions.assertEquals(List.of(source), sources);
        Assertions.assertEquals(0, sounds.getCount(), "the listener drops the sounds it took");
    }

    @Test
    void on_tick_should_refuse_a_game_whose_sound_effects_system_is_not_its_animation_sound_service() {
        GameDefinition shared = new GameDefinition.Builder()
                .useSystem(SoundEffects.KEY, context -> new StandardSoundEffects())
                .useSystem(AnimationSystem.KEY, context -> createAnimationSystem(context.require(SoundEffects.KEY)))
                .build();
        GameDefinition different = new GameDefinition.Builder()
                .useSystem(SoundEffects.KEY, context -> new StandardSoundEffects())
                .useSystem(AnimationSystem.KEY, context -> createAnimationSystem(new StandardSoundEffects()))
                .build();
        Game sharedGame = Game.create(shared, createSetup());
        Game differentGame = Game.create(different, createSetup());
        Simulation simulation = new Simulation(sharedGame);
        SoundEffectListener listener = new SoundEffectListener(simulation.getEffects(), effect -> Assertions.fail("played " + effect));

        listener.onTick(sharedGame, 0);

        Assertions.assertThrows(IllegalStateException.class, () -> listener.onTick(differentGame, 0));
    }

    @Test
    void on_tick_should_play_no_sound_of_a_tick_the_client_does_not_present() {
        Unit source = new Unit(SOURCE_INDEX);
        Game game = createOwnInterpreterGame(source);
        SoundEffects sounds = game.getSystem(SoundEffects.KEY);
        Simulation simulation = new Simulation(game);
        TickEffects journal = simulation.getEffects();
        List<String> played = new ArrayList<>();

        source.setPosition(UNIT_X, UNIT_Y);
        simulation.addTickListener(new SoundEffectListener(journal, playing(effect -> played.add(describe(effect)))));
        journal.setPresenting(false);
        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(0, journal.getQueuedCount(), "the journal holds no sound of the ticks it does not present");
        Assertions.assertEquals(0, sounds.getCount(), "the listener drops them");

        journal.setPresenting(true);
        source.setPosition(MOVED_X, UNIT_Y);
        simulation.tick();

        Assertions.assertEquals(1, journal.play(), "presenting resumes without the sounds of the earlier ticks");
        Assertions.assertEquals(List.of("click " + MOVED_X + " " + UNIT_Y), played);
    }
}

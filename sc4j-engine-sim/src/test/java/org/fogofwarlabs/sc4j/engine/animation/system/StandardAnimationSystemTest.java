package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationScenario;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects;
import org.fogofwarlabs.sc4j.engine.animation.effect.WeaponEffects;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.pack.PackContentReader;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.random.RandomState;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the engine default animation system: an engine-only run of a JSON animation pack written by the test, playing, stopping and updating
 * one entity through the system, and a binding that restarts the running animation.
 */
final class StandardAnimationSystemTest {
    private static final long SEED = 0x5eed_0e4aL;
    private static final int TICK_COUNT = 40;
    private static final int SNAPSHOT_TICK = 14;
    private static final int UNIT_LIMIT = 4;
    private static final int FRAME_SIZE = 2;
    private static final int FRAME_COLUMNS = 4;
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int SHOWN_FRAME = 3;
    private static final int RESTART_TICKS = 3;

    private static final @NotNull String PACK_MANIFEST = """
                                                         {"format": 1, "namespace": "test", "spriteSheets": {"soldier": "units/soldier.json"}, "content": "content.json"}
                                                         """;
    private static final @NotNull String PACK_CONTENT = """
                                                        {"format": 1, "animationSets": ["soldier"], "visuals": {"soldier": {"animationSet": "soldier"}},
                                                         "units": {"soldier": {"visual": "soldier"}}}
                                                        """;
    private static final @NotNull String SOLDIER_DEFINITION = """
                                                              {
                                                                "layers": [{"role": "color", "image": "soldier.png"}],
                                                                "frameWidth": 2, "frameHeight": 2, "columns": 4, "rows": 1, "anchor": {"x": 1, "y": 1},
                                                                "animations": {
                                                                  "idle": [{"frame": 0}, {"wait": 2}, {"frame": 1}, {"waitRandom": [1, 3]}, {"randomJump": "walk", "chance": 96},
                                                                           {"jump": "idle"}],
                                                                  "walk": [{"frame": 2}, {"call": "step"}, {"frame": 3}, {"attack": 0}, {"wait": 1}, {"jump": "idle"}],
                                                                  "step": [{"wait": 2}, {"return": true}]
                                                                }
                                                              }
                                                              """;

    /**
     * The frame after each tick: the idle animation shows {@code 0} for two ticks and {@code 1} for one to three ticks, the walk block {@code 2} for
     * two ticks in the called step and {@code 3} for one tick.
     */
    private static final int @NotNull [] EXPECTED_FRAMES = {0, 0, 1, 0, 0, 1, 1, 1, 2, 2, 3, 0, 0, 1, 2, 2, 3, 0, 0, 1,
                                                            0, 0, 1, 0, 0, 1, 0, 0, 1, 1, 1, 0, 0, 1, 2, 2, 3, 0, 0, 1};
    /**
     * The position after each tick: after the idle waits {@code 2} and {@code 4}, after the step wait {@code 13} and after the walk wait {@code 11}.
     */
    private static final int @NotNull [] EXPECTED_POSITIONS = {2, 2, 4, 2, 2, 4, 4, 4, 13, 13, 11, 2, 2, 4, 13, 13, 11, 2, 2, 4,
                                                               2, 2, 4, 2, 2, 4, 2, 2, 4, 4, 4, 2, 2, 4, 13, 13, 11, 2, 2, 4};
    /**
     * The random draws of the run: one for each random wait and one for each random jump.
     */
    private static final int EXPECTED_DRAWS = 17;
    private static final @NotNull List<@NotNull String> EXPECTED_EFFECTS = List.of("11: weapon 1 0", "17: weapon 1 0", "37: weapon 1 0");

    /**
     * Records the weapon effects an animation asks for with the game time.
     */
    private static final class RecordingWeaponEffects implements WeaponEffects {
        private final @NotNull List<@NotNull String> calls;

        private @Nullable Game game;

        private RecordingWeaponEffects() {
            this.calls = new ArrayList<>();

            this.game = null;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game = game;
        }

        @Override
        public void fireWeapon(@NotNull Animated animated, int mountIndex) {
            Game attached = this.game;
            int gameTime = attached != null ? attached.getClock().getGameTime() : -1;

            this.calls.add(gameTime + ": weapon " + animated.getEntity().getIndex() + " " + mountIndex);
        }
    }

    /**
     * Binds the units like the engine binding and restarts their animation every tick.
     */
    private static final class RestartingBinding extends UnitVisualBinding {
        @Override
        public void bind(@NotNull Unit unit, @NotNull VisualSelection selection) {
            super.bind(unit, selection);

            selection.setRestarted(true);
        }
    }

    /**
     * Holds the observations of one run.
     */
    private static final class Run {
        private final int @NotNull [] frames;
        private final int @NotNull [] positions;
        private final long @NotNull [] hashes;

        private final @NotNull RandomState random;
        private final @NotNull List<@NotNull String> effects;

        private Run(int @NotNull [] frames, int @NotNull [] positions, long @NotNull [] hashes, @NotNull RandomState random,
                    @NotNull List<@NotNull String> effects) {
            this.frames    = frames;
            this.positions = positions;
            this.hashes    = hashes;

            this.random  = random;
            this.effects = effects;
        }
    }

    private static @NotNull Run run(@NotNull PackAssets pack) throws IOException {
        RecordingWeaponEffects effects = new RecordingWeaponEffects();
        Game game = createGame(pack, effects);
        Simulation simulation = new Simulation(game);
        VisualState visuals = game.getSystem(AnimationSystem.KEY).findVisuals(Unit.KIND);
        Unit unit = game.getPool(Unit.KIND).findFirstUsed();
        int[] frames = new int[TICK_COUNT];
        int[] positions = new int[TICK_COUNT];
        long[] hashes = new long[TICK_COUNT];

        Assertions.assertNotNull(visuals);
        Assertions.assertNotNull(unit);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();

            frames[tick]    = visuals.getFrame(unit);
            positions[tick] = visuals.getPosition(unit);
            hashes[tick]    = game.computeStateHash();
        }

        Assertions.assertSame(AnimationKind.IDLE, visuals.findAnimationKind(unit));

        return new Run(frames, positions, hashes, game.getRandom().saveState(), List.copyOf(effects.calls));
    }

    /**
     * Returns the state of the engine default generator of the runs' seed after a number of draws.
     */
    private static @NotNull RandomState drawRandom(int draws) {
        PcgRandom random = new PcgRandom(SEED, PcgRandom.DEFAULT_STREAM);

        random.setActive(true);

        for (int draw = 0; draw < draws; draw++) {
            random.next();
        }

        return random.saveState();
    }

    /**
     * Creates the game of one run: the pack's content with its animations, the engine default animation system with the unit binding and the
     * recording weapon effects as its tick phase, and one complete soldier, which the phase gives its visual and the idle animation on the first
     * tick. Every game reads the pack's content again into its own content.
     */
    private static @NotNull Game createGame(@NotNull PackAssets pack, @NotNull RecordingWeaponEffects effects) throws IOException {
        AnimationServices services = new AnimationServices.Builder().add(WeaponEffects.class, effects).build();
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(AnimationSystem.KEY, context -> new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
                                                                                                .setServices(services)
                                                                                                .setCallStackCapacity(CALL_STACK_CAPACITY)
                                                                                                .build())
                .addTickPhase(AnimationSystem.KEY);

        PackContentReader.read(pack, builder.getContent()).register(builder.getContent());

        GameDefinition definition = builder.build();
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .setSeed(SEED)
                .build();
        Game game = Game.create(definition, setup);
        UnitType soldierType = game.getContent().getDefinition().getTypes(UnitType.KIND).get(ContentId.of("test", "soldier"));
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), soldierType, 0, 0);

        Assertions.assertNotNull(unit);

        game.getUnitLifecycle().complete(unit);

        return game;
    }

    private static void writePack(@NotNull Path packFolder) throws IOException {
        BufferedImage picture = new BufferedImage(FRAME_SIZE * FRAME_COLUMNS, FRAME_SIZE, BufferedImage.TYPE_INT_ARGB);

        Files.createDirectories(packFolder.resolve("units"));
        Files.writeString(packFolder.resolve("pack.json"), PACK_MANIFEST, StandardCharsets.UTF_8);
        Files.writeString(packFolder.resolve("content.json"), PACK_CONTENT, StandardCharsets.UTF_8);
        Files.writeString(packFolder.resolve("units/soldier.json"), SOLDIER_DEFINITION, StandardCharsets.UTF_8);
        ImageIO.write(picture, "png", packFolder.resolve("units/soldier.png").toFile());
    }

    @Test
    void standard_pack_animation_runs_with_fixed_frames_waits_and_hash(@TempDir Path packFolder) throws IOException {
        writePack(packFolder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(packFolder))) {
            SpriteSheet sheet = pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("soldier"));
            Run first = run(pack);
            Run second = run(pack);

            Assertions.assertEquals(FRAME_COLUMNS, sheet.getLayout().getFrameCount());
            Assertions.assertArrayEquals(EXPECTED_FRAMES, first.frames, () -> "frames " + Arrays.toString(first.frames));
            Assertions.assertArrayEquals(EXPECTED_POSITIONS, first.positions, () -> "positions " + Arrays.toString(first.positions));
            Assertions.assertEquals(drawRandom(EXPECTED_DRAWS), first.random);
            Assertions.assertEquals(EXPECTED_EFFECTS, first.effects, () -> "effects " + first.effects);
            Assertions.assertArrayEquals(first.hashes, second.hashes);
            Assertions.assertArrayEquals(first.frames, second.frames);
        }
    }

    @Test
    void standard_pack_animation_restored_from_a_state_snapshot_continues_with_the_same_frames(@TempDir Path packFolder) throws IOException {
        writePack(packFolder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(packFolder))) {
            Game captured = createGame(pack, new RecordingWeaponEffects());
            Simulation capturedSimulation = new Simulation(captured);
            long[] expected = new long[TICK_COUNT - SNAPSHOT_TICK];
            long[] restoredHashes = new long[TICK_COUNT - SNAPSHOT_TICK];

            for (int tick = 0; tick < SNAPSHOT_TICK; tick++) {
                capturedSimulation.tick();
            }

            StateSnapshot snapshot = StateSnapshot.capture(captured);
            Game restored = createGame(pack, new RecordingWeaponEffects());
            Simulation restoredSimulation = new Simulation(restored);

            for (int tick = 0; tick < expected.length; tick++) {
                capturedSimulation.tick();
                expected[tick] = captured.computeStateHash();
            }

            snapshot.restore(restored);

            for (int tick = 0; tick < restoredHashes.length; tick++) {
                restoredSimulation.tick();
                restoredHashes[tick] = restored.computeStateHash();
            }

            Unit unit = restored.getPool(Unit.KIND).findFirstUsed();
            VisualState visuals = restored.getSystem(AnimationSystem.KEY).findVisuals(Unit.KIND);

            Assertions.assertNotNull(unit);
            Assertions.assertNotNull(visuals);
            Assertions.assertArrayEquals(expected, restoredHashes);
            Assertions.assertEquals(EXPECTED_POSITIONS[TICK_COUNT - 1], visuals.getPosition(unit));
            Assertions.assertEquals(EXPECTED_FRAMES[TICK_COUNT - 1], visuals.getFrame(unit));
        }
    }

    @Test
    void play_stop_and_update_drive_the_animation_of_one_entity() {
        AnimationProgram program = AnimationScenario.createProgram(List.of(new ShowFrame(SHOWN_FRAME), new Wait(2), End.INSTANCE));
        AnimationServices services = new AnimationServices.Builder().build();
        AnimationScenario scenario = new AnimationScenario(program, services, CALL_STACK_CAPACITY);
        AnimationScenario other = new AnimationScenario(program, services, CALL_STACK_CAPACITY);
        AnimationSystem animations = scenario.getGame().getSystem(AnimationSystem.KEY);
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        Unit otherUnit = other.spawnUnit(0, 0);

        Assertions.assertSame(scenario.getGame().getContent().getDefinition().getAnimations(), animations.getLibrary());
        Assertions.assertEquals(AnimationRunner.DEFAULT_INSTRUCTION_LIMIT, animations.getInstructionLimit());
        Assertions.assertNull(animations.findService(SoundEffects.class));
        Assertions.assertNull(animations.findVisuals(Projectile.KIND));
        Assertions.assertFalse(animations.play(unit, AnimationKind.IDLE));

        state.setVisualType(unit, scenario.getVisualType());

        Assertions.assertFalse(animations.play(unit, AnimationKind.WALK));
        Assertions.assertTrue(animations.play(unit, AnimationKind.IDLE));
        Assertions.assertTrue(animations.isPlaying(unit));

        animations.update(unit);

        Assertions.assertEquals(SHOWN_FRAME, state.getFrame(unit));

        animations.stop(unit);

        Assertions.assertFalse(animations.isPlaying(unit));
        Assertions.assertThrows(IllegalArgumentException.class, () -> animations.isPlaying(otherUnit));
    }

    @Test
    void a_restarted_selection_starts_the_running_animation_again() {
        AnimationProgram program = AnimationScenario.createProgram(List.of(new ShowFrame(1), new Wait(1), new ShowFrame(SHOWN_FRAME),
                                                                           new Wait(TICK_COUNT), End.INSTANCE));
        AnimationScenario restarted = new AnimationScenario(program, new StandardAnimationSystem.Builder().addBinding(new RestartingBinding()));
        AnimationScenario kept = new AnimationScenario(program, new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding()));
        Simulation restartedSimulation = new Simulation(restarted.getGame());
        Simulation keptSimulation = new Simulation(kept.getGame());
        Unit restartedUnit = restarted.spawnUnit(0, 0);
        Unit keptUnit = kept.spawnUnit(0, 0);

        for (int tick = 0; tick < RESTART_TICKS; tick++) {
            restartedSimulation.tick();
            keptSimulation.tick();
        }

        Assertions.assertEquals(1, restarted.getState().getFrame(restartedUnit));
        Assertions.assertEquals(SHOWN_FRAME, kept.getState().getFrame(keptUnit));
    }

    @Test
    void play_should_throw_illegal_state_exception_when_the_system_is_not_attached() {
        AnimationProgram program = AnimationScenario.createProgram(List.of(new ShowFrame(SHOWN_FRAME), End.INSTANCE));
        AnimationScenario scenario = new AnimationScenario(program, new AnimationServices.Builder().build(), CALL_STACK_CAPACITY);
        Unit unit = scenario.spawnUnit(0, 0);
        StandardAnimationSystem detached = new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding()).build();

        Assertions.assertThrows(IllegalStateException.class, () -> detached.play(unit, AnimationKind.IDLE));
    }

    @Test
    void builder_should_reject_a_kind_bound_twice_and_limits_below_one() {
        StandardAnimationSystem.Builder builder = new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding());

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addBinding(new UnitVisualBinding()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setCallStackCapacity(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setInstructionLimit(0));
        Assertions.assertDoesNotThrow(() -> builder.addBinding(new ProjectileVisualBinding()));
    }
}

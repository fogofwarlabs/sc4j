package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Jump;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSelector;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprite;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprites;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.resource.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.visibility.Sighting;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests that {@link UnitSpriteLayer} draws a unit from the sprite of the clip it plays: the sprite of a walk clip with its own sheet while the
 * unit walks and the standing sprite while it stands. Also tests that it draws a remembered unit from the sprite of the clip it played when the
 * viewed player last saw it.
 */
final class UnitSpriteLayerTest {
    private static final int MAP_TILES = 16;
    private static final int MAP_SIZE = MAP_TILES * SkirmishScenario.TILE_SIZE;
    private static final int TICK_LIMIT = 600;

    private static final int STRIDER_X = 96;
    private static final int STRIDER_Y = 96;
    private static final int MOVE_DISTANCE = 96;
    private static final int LOOKOUT_DISTANCE = 64;

    private static final int STRIDER_EXTENT = 6;
    private static final int STRIDER_HIT_POINTS = 40;
    private static final int STRIDER_SPEED = 320;
    private static final int STRIDER_ACCELERATION = 64;
    private static final int STRIDER_STOPPING_DISTANCE = 1024;
    private static final int STRIDER_TURN_RATE = 40;

    private static final int STAND_FRAMES = 2;
    private static final int WALK_FRAMES = 4;
    private static final int WALK_FACINGS = 2;
    private static final int WALK_START = 3;

    /**
     * Holds sprite sheets by key.
     */
    private static final class SheetProvider implements ResourceProvider {
        private final @NotNull Map<@NotNull ResourceKey, @NotNull SpriteSheet> sheets;

        private SheetProvider() {
            this.sheets = new HashMap<>();
        }

        private void add(@NotNull String name, int frameCount) {
            SpriteLayout.Builder layout = new SpriteLayout.Builder(1, 1, frameCount, 1);

            for (int frame = 0; frame < frameCount; frame++) {
                layout.addFrame(new SpriteFrame(0, 0, 1, 1, frame, 0));
            }

            SheetLayer color = SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(frameCount, 1, new int[frameCount]));

            this.sheets.put(ResourceKey.of(name), new SpriteSheet(layout.build(), List.of(color)));
        }

        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            SpriteSheet sheet = type == ResourceTypes.SPRITE_SHEET ? this.sheets.get(key) : null;

            if (sheet == null) {
                throw ResourceNotFoundException.create(type, key);
            }

            return type.cast(sheet);
        }
    }

    /**
     * A unit sprite layer that records the sprite of the last frame it selected.
     */
    private static final class RecordingLayer extends UnitSpriteLayer {
        private @Nullable VisualSprite selected;
        private @Nullable VisualSprite selectedSighting;

        private RecordingLayer(@NotNull RecordingCanvas canvas, @NotNull GameView view, @NotNull VisualSprites sprites) {
            super(canvas, view, sprites);
        }

        @Override
        public int selectFrame(@NotNull UnitView unitView, @NotNull VisualSprite sprite, @NotNull WorldProjection projection) {
            this.selected = sprite;

            return super.selectFrame(unitView, sprite, projection);
        }

        @Override
        public int selectSightingFrame(@NotNull Sighting sighting, @NotNull VisualSprite sprite, @NotNull WorldProjection projection) {
            this.selectedSighting = sprite;

            return super.selectSightingFrame(sighting, sprite, projection);
        }

        private @Nullable VisualSprite takeSelected() {
            VisualSprite sprite = this.selected;

            this.selected = null;

            return sprite;
        }

        private @Nullable VisualSprite takeSelectedSighting() {
            VisualSprite sprite = this.selectedSighting;

            this.selectedSighting = null;

            return sprite;
        }
    }

    /**
     * Holds a game of the skirmish content on an open map with a strider type, whose visual has a standing clip and a walk clip with its own
     * sheet, and the sheets of both clips.
     */
    private static final class StriderWorld {
        private final @NotNull SkirmishScenario scenario;
        private final @NotNull VisualType visual;
        private final @NotNull UnitType strider;

        private final @NotNull Game game;
        private final @NotNull SheetProvider provider;

        private StriderWorld(int playerCount) {
            SkirmishScenario skirmish = new SkirmishScenario();
            MotionProfile stride = new MotionProfile(ContentId.of("test", "stride"));
            VisualType striderVisual = new VisualType(ContentId.of("test", "strider"));
            UnitType striderType = new UnitType(ContentId.of("test", "strider"));
            List<AnimationInstruction> instructions = List.of(new ShowFrame(0), new Wait(1), new Jump(0),
                                                              new ShowFrame(1), new Wait(1), new Jump(WALK_START));
            AnimationProgram program = new AnimationProgram(ContentId.of("test", "strider"), instructions, List.of());
            AnimationSet set = new AnimationSet.Builder(ContentId.of("test", "strider"))
                    .setAnimation(AnimationKind.IDLE, program, 0)
                    .setAnimation(AnimationKind.WALK, program, WALK_START, ResourceKey.of("strider-walk"), WALK_FACINGS)
                    .build();
            GameDefinition.Builder builder = skirmish.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                                     .useSystem(AnimationSystem.KEY, context -> new StandardAnimationSystem.Builder()
                                                             .addBinding(new UnitVisualBinding())
                                                             .build())
                                                     .addTickPhase(AnimationSystem.KEY);
            ContentRegistry content = builder.getContent();
            GameSetup.Builder setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]));
            SheetProvider sheets = new SheetProvider();

            content.setAnimations(new AnimationLibrary(List.of(), List.of(skirmish.getFigureProgram(), program),
                                                       List.of(skirmish.getFigureSet(), set)));
            content.register(stride, new TypeDefinition.Builder<>(MotionProfile.KIND)
                    .set(MotionProperties.TOP_SPEED, STRIDER_SPEED)
                    .set(MotionProperties.ACCELERATION, STRIDER_ACCELERATION)
                    .set(MotionProperties.STOPPING_DISTANCE, STRIDER_STOPPING_DISTANCE)
                    .set(MotionProperties.TURN_RATE, STRIDER_TURN_RATE)
                    .build());
            content.register(striderVisual, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.ANIMATION_SET, set).build());
            content.register(striderType, new TypeDefinition.Builder<>(UnitType.KIND)
                    .set(UnitProperties.COLLISION, CollisionShape.box(STRIDER_EXTENT))
                    .set(UnitProperties.MOTION_PROFILE, stride)
                    .set(UnitProperties.HIT_POINTS, STRIDER_HIT_POINTS)
                    .set(UnitProperties.VISUAL, striderVisual)
                    .build());

            for (int slot = 0; slot < playerCount; slot++) {
                setup.addPlayer(new PlayerSlot(slot, ControllerKind.HUMAN, Team.NONE, slot, null));
            }

            sheets.add("strider", STAND_FRAMES);
            sheets.add("strider-walk", WALK_FRAMES);

            this.scenario = skirmish;
            this.visual   = striderVisual;
            this.strider  = striderType;

            this.game     = Game.create(builder.build(), setup.build());
            this.provider = sheets;
        }

        /**
         * Spawns a strider of a player at the free position nearest to the strider's place.
         */
        private @NotNull Unit spawnStrider(int slot) {
            Unit unit = SkirmishScenario.spawnUnit(this.game, this.game.getPlayer(slot), this.strider, STRIDER_X, STRIDER_Y);

            Assertions.assertNotNull(unit);

            return unit;
        }

        /**
         * Orders a unit to move and runs the game's ticks until it moves.
         */
        private void startWalking(@NotNull Simulation simulation, @NotNull Unit unit) {
            MotionState motion = this.game.getSystem(MovementSystem.KEY).findMotionState();
            OrderTarget target = OrderTarget.ofPoint(STRIDER_X + MOVE_DISTANCE, STRIDER_Y);

            Assertions.assertNotNull(motion);

            this.game.getSystem(OrderSystem.KEY).assignOrder(unit, this.scenario.getMove(), target);

            for (int tick = 0; tick < TICK_LIMIT && motion.getCurrentSpeed(unit) == 0; tick++) {
                simulation.tick();
            }
        }
    }

    @Test
    void the_layer_draws_a_unit_from_the_sprite_of_the_clip_it_plays() throws IOException {
        StriderWorld world = new StriderWorld(1);
        Game game = world.game;
        Simulation simulation = new Simulation(game);
        GameView view = new StandardGameView.Builder(game).build();
        RecordingCanvas canvas = new RecordingCanvas(MAP_SIZE, MAP_SIZE);
        ViewTransform viewport = new ViewTransform(new SquareProjection());
        Unit unit = world.spawnStrider(0);
        UnitView unitView = view.getUnitView(unit);

        viewport.set(MAP_SIZE, MAP_SIZE, 0, 0, 1);
        simulation.tick();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             VisualSprites sprites = VisualSprites.open(world.provider, game.getContentDefinition(), residency.getPool(), MaterialSelector.STANDARD);
             RecordingLayer layer = new RecordingLayer(canvas, view, sprites)) {
            VisualSprite standing = sprites.findSprite(world.visual);
            VisualSprite walking = sprites.findSprite(world.visual, AnimationKind.WALK);

            Assertions.assertNotNull(standing);
            Assertions.assertNotNull(walking);
            Assertions.assertNotSame(standing, walking);
            Assertions.assertSame(AnimationKind.IDLE, unitView.findAnimationKind());

            layer.draw(viewport);

            Assertions.assertSame(standing, layer.takeSelected(), "a standing unit shows the standing sprite");

            world.startWalking(simulation, unit);

            Assertions.assertSame(AnimationKind.WALK, unitView.findAnimationKind());

            layer.draw(viewport);

            Assertions.assertSame(walking, layer.takeSelected(), "a walking unit shows the sprite of its walk clip");
        }
    }

    @Test
    void the_layer_draws_a_remembered_unit_from_the_sprite_of_the_clip_it_played_when_seen() throws IOException {
        StriderWorld world = new StriderWorld(2);
        Game game = world.game;
        Simulation simulation = new Simulation(game);
        Player viewer = game.getPlayer(0);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(viewer).build();
        RecordingCanvas canvas = new RecordingCanvas(MAP_SIZE, MAP_SIZE);
        ViewTransform viewport = new ViewTransform(new SquareProjection());
        Unit strider = world.spawnStrider(1);
        Unit lookout = SkirmishScenario.spawnUnit(game, viewer, world.scenario.getScout(), STRIDER_X, STRIDER_Y + LOOKOUT_DISTANCE);
        SightingMemory memory = new SightingMemory.Builder().setUnitFilter(UnitFilter.ANY).build(game, viewer);

        Assertions.assertNotNull(lookout);

        viewport.set(MAP_SIZE, MAP_SIZE, 0, 0, 1);
        world.startWalking(simulation, strider);
        memory.update(game.getSystem(VisibilitySystem.KEY));

        Sighting sighting = memory.findSighting(strider);

        Assertions.assertNotNull(sighting, "the memory holds the walking unit in sight");
        Assertions.assertSame(world.visual, sighting.findVisualType());
        Assertions.assertSame(AnimationKind.WALK, sighting.findAnimationKind(), "the sighting keeps the clip the unit played");

        game.getUnitLifecycle().remove(strider, RemovalCause.REMOVED, 0);

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             VisualSprites sprites = VisualSprites.open(world.provider, game.getContentDefinition(), residency.getPool(), MaterialSelector.STANDARD);
             RecordingLayer layer = new RecordingLayer(canvas, view, sprites)) {
            layer.draw(viewport);

            Assertions.assertNull(layer.takeSelectedSighting(), "a layer without memory draws no sighting");

            layer.setSightingMemory(memory);
            layer.draw(viewport);

            Assertions.assertSame(sprites.findSprite(world.visual, AnimationKind.WALK), layer.takeSelectedSighting(),
                                  "the remembered unit shows the sprite of the clip it played when seen");
        }
    }
}

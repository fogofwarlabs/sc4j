package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.Function;

/**
 * Tests that a {@link SightingMemory} keeps what one player last saw of the units of other players and drops it where the player looks again.
 */
final class SightingMemoryTest {
    private static final int MAP_SIZE = 32;
    private static final int TILE_SIZE = SkirmishScenario.TILE_SIZE;
    private static final int SCOUT_SIGHT_RANGE = 4 * TILE_SIZE;
    private static final int TOWER_SIGHT_RANGE = TILE_SIZE;
    private static final int TOWER_EXTENT = 48;
    private static final int UNIT_LIMIT = 8;

    private static final int TOWER_X = 496;
    private static final int TOWER_Y = 496;
    private static final int NEAR_X = 432;
    private static final int EDGE_X = 352;
    private static final int OUTSIDE_X = 320;
    private static final int FAR_X = 112;
    private static final int FAR_Y = 112;
    private static final int OTHER_FAR_X = 880;
    private static final int OTHER_FAR_Y = 880;

    private static final int WALK_DISTANCE = 3 * TILE_SIZE;
    private static final int TICK_LIMIT = 600;

    private static final int SHORT_DURATION = 3;
    private static final int BAD_HEADING_STEP = -1;

    private static final @NotNull UnitType SCOUT = new UnitType(ContentId.of("test", "scout"));
    private static final @NotNull UnitType TOWER = new UnitType(ContentId.of("test", "tower"));

    private static final @NotNull SystemKey<MemorySystem> MEMORY_KEY = SystemKey.of("test-sighting-memory", MemorySystem.class);

    /**
     * Holds a memory of the game as a local part of the game's state snapshot.
     */
    private static final class MemorySystem implements GameSystem {
        private final @NotNull Function<@NotNull Game, @NotNull SightingMemory> factory;

        private @Nullable SightingMemory memory;

        private MemorySystem(@NotNull Function<@NotNull Game, @NotNull SightingMemory> factory) {
            this.factory = factory;
        }

        @Override
        public void attach(@NotNull Game game) {
            SightingMemory created = this.factory.apply(game);

            this.memory = created;

            game.addStateContributor(MEMORY_KEY.getName(), created, StateScope.LOCAL);
        }

        private @NotNull SightingMemory getMemory() {
            return Assertions.assertInstanceOf(SightingMemory.class, this.memory);
        }
    }

    /**
     * Writes one sighting with a heading step out of range into its local section.
     */
    private static final class HeadingCorruptingMemory extends SightingMemory {
        private HeadingCorruptingMemory(@NotNull Game game) {
            super(new Builder(), game, game.getPlayer(0));
        }

        @Override
        public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(1);
            writer.writeLong(0L);
            writer.writeInt(0);
            writer.writeType(TOWER);
            writer.writePlayer(null);

            for (int value = 0; value < 6; value++) {
                writer.writeInt(0);
            }

            writer.writeType(null);
            writer.writeType(null);
            writer.writeInt(0);
            writer.writeInt(BAD_HEADING_STEP);
            writer.writeInt(0);
        }
    }

    private static @NotNull SightingMemory createStructureMemory(@NotNull Game game) {
        return new SightingMemory.Builder().build(game, game.getPlayer(0));
    }

    private static @NotNull SightingMemory createUnitMemory(@NotNull Game game) {
        return new SightingMemory.Builder().setUnitFilter(UnitFilter.ANY).build(game, game.getPlayer(0));
    }

    private static @NotNull Unit createUnit(@NotNull Game game, int playerIndex, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(playerIndex), type, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private static @NotNull GameSetup createSetup(@NotNull MapModel map) {
        GameSetup.Builder setup = new GameSetup.Builder(new MapReference(map.getName(), 0L, new byte[0]));

        for (int slot = 0; slot < 2; slot++) {
            setup.addPlayer(new PlayerSlot(slot, ControllerKind.HUMAN, Team.NONE, slot, null));
        }

        return setup.build();
    }

    private static @NotNull Game createGame(@Nullable Function<@NotNull Game, @NotNull SightingMemory> memoryFactory) {
        MapModel map = SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE);
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setMaps(setup -> map)
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
                .addTickPhase(VisibilitySystem.KEY);

        if (memoryFactory != null) {
            builder.useSystem(MEMORY_KEY, context -> new MemorySystem(memoryFactory));
        }

        builder.getContent().register(SCOUT, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.SIGHT_RANGE, SCOUT_SIGHT_RANGE).build());
        builder.getContent().register(TOWER, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.SIGHT_RANGE, TOWER_SIGHT_RANGE)
                                                                                        .set(UnitProperties.COLLISION, CollisionShape.box(TOWER_EXTENT))
                                                                                        .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                        .build());

        return Game.create(builder.build(), createSetup(map));
    }

    /**
     * Creates a skirmish game whose units play the animations of their visuals, with a memory of every unit of the first player.
     */
    private static @NotNull Game createSkirmishGame(@NotNull SkirmishScenario skirmish) {
        MapModel map = SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE);
        GameDefinition.Builder builder = skirmish.createDefinition(map)
                                                 .useSystem(AnimationSystem.KEY, context -> new StandardAnimationSystem.Builder()
                                                         .addBinding(new UnitVisualBinding())
                                                         .build())
                                                 .addTickPhase(AnimationSystem.KEY)
                                                 .useSystem(MEMORY_KEY, context -> new MemorySystem(SightingMemoryTest::createUnitMemory));

        return Game.create(builder.build(), createSetup(map));
    }

    @Test
    void update_should_keep_a_seen_structure_until_its_ground_is_seen_again_without_it() {
        Game game = createGame(null);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player viewer = game.getPlayer(0);
        SightingMemory memory = new SightingMemory.Builder().build(game, viewer);
        Unit scout = createUnit(game, 0, SCOUT, NEAR_X, TOWER_Y);
        Unit tower = createUnit(game, 1, TOWER, TOWER_X, TOWER_Y);
        Unit walker = createUnit(game, 1, SCOUT, NEAR_X, TOWER_Y + TILE_SIZE);

        simulation.tick();
        memory.update(visibility);

        Sighting sighting = memory.findSighting(tower);

        Assertions.assertEquals(1, memory.getSightings().size(), "only the structure of the other player is remembered");
        Assertions.assertNotNull(sighting);
        Assertions.assertNull(memory.findSighting(scout), "the player's own units are not remembered");
        Assertions.assertNull(memory.findSighting(walker), "a unit of no structure type is not remembered by default");
        Assertions.assertSame(TOWER, sighting.getType());
        Assertions.assertSame(game.getPlayer(1), sighting.findOwner());
        Assertions.assertEquals(TOWER_X, sighting.getX());
        Assertions.assertEquals(TOWER_Y, sighting.getY());
        Assertions.assertSame(sighting, memory.findSightingAt(TOWER_X, TOWER_Y));
        Assertions.assertTrue(sighting.hasTag(UnitTag.STRUCTURE), "the sighting reads the tags of the type when seen");
        Assertions.assertNull(sighting.findVisualType(), "a unit without visual shows none");

        scout.setPosition(FAR_X, FAR_Y);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertFalse(visibility.isUnitVisible(viewer, tower));
        Assertions.assertSame(sighting, memory.findSightingAt(TOWER_X, TOWER_Y), "a structure out of sight stays remembered");

        game.getUnitLifecycle().remove(tower, RemovalCause.REMOVED, 0);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertSame(sighting, memory.findSightingAt(TOWER_X, TOWER_Y), "the memory keeps a structure that left the game unseen");
        Assertions.assertNull(sighting.findUnit(), "the sighting no longer finds the unit that left the game");

        scout.setPosition(NEAR_X, TOWER_Y);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertTrue(memory.getSightings().isEmpty(), "a sight of the ground without the structure drops it");
    }

    @Test
    void update_should_drop_a_structure_that_left_the_game_when_any_cell_under_its_seen_bounds_is_seen_again() {
        Game game = createGame(null);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player viewer = game.getPlayer(0);
        SightingMemory memory = new SightingMemory.Builder().build(game, viewer);
        Unit scout = createUnit(game, 0, SCOUT, EDGE_X, TOWER_Y);
        Unit tower = createUnit(game, 1, TOWER, TOWER_X, TOWER_Y);

        simulation.tick();
        memory.update(visibility);

        Assertions.assertFalse(visibility.isVisible(viewer, TOWER_X, TOWER_Y));
        Assertions.assertNotNull(memory.findSighting(tower), "a structure whose edge is in sight is remembered");

        scout.setPosition(OUTSIDE_X, TOWER_Y);
        game.getUnitLifecycle().remove(tower, RemovalCause.REMOVED, 0);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertEquals(1, memory.getSightings().size(), "a sight of the ground next to the structure keeps it");

        scout.setPosition(EDGE_X, TOWER_Y);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertFalse(visibility.isVisible(viewer, TOWER_X, TOWER_Y));
        Assertions.assertTrue(memory.getSightings().isEmpty(), "a sight of the edge without the structure drops it");
    }

    @Test
    void update_should_remember_the_units_of_the_filter_for_the_duration() {
        Game game = createGame(null);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        SightingMemory memory = new SightingMemory.Builder().setUnitFilter(UnitFilter.ANY).setDuration(SHORT_DURATION).build(game, game.getPlayer(0));
        Unit scout = createUnit(game, 0, SCOUT, NEAR_X, TOWER_Y);
        Unit walker = createUnit(game, 1, SCOUT, TOWER_X, TOWER_Y);

        simulation.tick();
        memory.update(visibility);

        Assertions.assertNotNull(memory.findSighting(walker), "the filter chooses the remembered units");

        walker.setPosition(OTHER_FAR_X, OTHER_FAR_Y);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertTrue(memory.getSightings().isEmpty(), "a unit that left a position in sight is no longer remembered there");

        walker.setPosition(TOWER_X, TOWER_Y);
        simulation.tick();
        memory.update(visibility);
        scout.setPosition(FAR_X, FAR_Y);

        for (int tick = 1; tick < SHORT_DURATION; tick++) {
            simulation.tick();
            memory.update(visibility);

            Assertions.assertNotNull(memory.findSighting(walker), "the sighting lasts the duration");
        }

        simulation.tick();
        memory.update(visibility);

        Assertions.assertTrue(memory.getSightings().isEmpty(), "the sighting ends after the duration");
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SightingMemory.Builder().setDuration(0));
    }

    @Test
    void local_snapshot_brings_the_sightings_of_a_registered_memory_back() throws IOException {
        Game game = createGame(SightingMemoryTest::createStructureMemory);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        SightingMemory memory = game.getSystem(MEMORY_KEY).getMemory();
        Unit scout = createUnit(game, 0, SCOUT, NEAR_X, TOWER_Y);
        Unit tower = createUnit(game, 1, TOWER, TOWER_X, TOWER_Y);

        simulation.tick();
        memory.update(visibility);
        scout.setPosition(FAR_X, FAR_Y);
        simulation.tick();
        memory.update(visibility);

        Sighting captured = memory.findSighting(tower);
        StateSnapshot snapshot = StateSnapshot.capture(game);

        Assertions.assertNotNull(captured);

        scout.setPosition(NEAR_X, TOWER_Y);
        game.getUnitLifecycle().remove(tower, RemovalCause.REMOVED, 0);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertTrue(memory.getSightings().isEmpty());

        snapshot.restore(game);

        Sighting sighting = memory.findSighting(tower);

        Assertions.assertNotNull(sighting, "the restore brings the sighting back with its unit");
        Assertions.assertEquals(TOWER_X, sighting.getX());
        Assertions.assertSame(TOWER, sighting.getType());
        Assertions.assertSame(game.getPlayer(1), sighting.findOwner());
        Assertions.assertSame(captured.getHeading(), sighting.getHeading(), "the restore brings the look back");
        Assertions.assertEquals(captured.getVisualFrame(), sighting.getVisualFrame());
        Assertions.assertSame(captured.findVisualType(), sighting.findVisualType());
        Assertions.assertSame(captured.findAnimationKind(), sighting.findAnimationKind());
    }

    @Test
    void local_snapshot_brings_the_look_of_a_remembered_unit_back() throws IOException {
        SkirmishScenario skirmish = new SkirmishScenario();
        Game game = createSkirmishGame(skirmish);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        MotionState motion = game.getSystem(MovementSystem.KEY).findMotionState();
        SightingMemory memory = game.getSystem(MEMORY_KEY).getMemory();
        Unit lookout = SkirmishScenario.spawnUnit(game, game.getPlayer(0), skirmish.getKeeper(), NEAR_X, TOWER_Y);
        Unit walker = SkirmishScenario.spawnUnit(game, game.getPlayer(1), skirmish.getKeeper(), TOWER_X, TOWER_Y);

        Assertions.assertNotNull(motion);
        Assertions.assertNotNull(lookout);
        Assertions.assertNotNull(walker);

        game.getSystem(OrderSystem.KEY).assignOrder(walker, skirmish.getMove(), OrderTarget.ofPoint(TOWER_X + WALK_DISTANCE, TOWER_Y));

        for (int tick = 0; tick < TICK_LIMIT && motion.getCurrentSpeed(walker) == 0; tick++) {
            simulation.tick();
        }

        memory.update(visibility);

        Sighting captured = memory.findSighting(walker);
        StateSnapshot snapshot = StateSnapshot.capture(game);

        Assertions.assertNotNull(captured, "the memory holds the walking unit in sight");
        Assertions.assertSame(skirmish.getFigure(), captured.findVisualType());
        Assertions.assertSame(AnimationKind.WALK, captured.findAnimationKind(), "the sighting keeps the clip the unit plays");

        game.getUnitLifecycle().remove(walker, RemovalCause.REMOVED, 0);
        simulation.tick();
        memory.update(visibility);

        Assertions.assertTrue(memory.getSightings().isEmpty());

        snapshot.restore(game);

        Sighting sighting = memory.findSighting(walker);

        Assertions.assertNotNull(sighting, "the restore brings the sighting back with its unit");
        Assertions.assertSame(captured.findVisualType(), sighting.findVisualType(), "the restore brings the look back");
        Assertions.assertSame(captured.findAnimationKind(), sighting.findAnimationKind());
        Assertions.assertEquals(captured.getVisualFrame(), sighting.getVisualFrame());
        Assertions.assertSame(captured.getHeading(), sighting.getHeading());
    }

    @Test
    void local_snapshot_with_a_heading_step_out_of_range_fails() {
        Game game = createGame(HeadingCorruptingMemory::new);
        StateSnapshot snapshot = StateSnapshot.capture(game);

        Assertions.assertThrows(IOException.class, () -> snapshot.restore(game));
    }
}

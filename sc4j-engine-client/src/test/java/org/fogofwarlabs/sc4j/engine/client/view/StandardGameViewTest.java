package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.cargo.CargoSystem;
import org.fogofwarlabs.sc4j.engine.cargo.StandardCargoSystem;
import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.projectile.StandardProjectileSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Tests that {@link StandardGameView} shows the players, units, facets, visibility and resources of a game, also for dying units and growing pools.
 */
final class StandardGameViewTest {
    private static final int SCOUT_X = 400;
    private static final int SCOUT_Y = 144;
    private static final int MAP_SIZE = 48 * 32;
    private static final int TICKS = 8;

    private static final int MAP_TILES = 16;
    private static final int RALLY_X = 7;
    private static final int RALLY_Y = 9;
    private static final int DYING_TIME = 4;

    private static final int GROWN_COUNT = 3;
    private static final int LARGEST_CAPACITY = 8;
    private static final int FLIGHT_TIME = 100;
    private static final int ARROW_SPEED = 512;
    private static final int ARROW_TURN_RATE = 127;
    private static final int TARGET_SPACING = 32;

    private static final int ENEMY_SLOT = 1;
    private static final int RAIDER_DISTANCE = 48;
    private static final int FOGGED_POSITION = MAP_SIZE - 32;

    /**
     * Reads the mark a test game gives each unit.
     */
    private interface MarkView extends UnitFacet {
        /**
         * @return the unit's mark
         */
        int getMark();
    }

    /**
     * Lays out a pool of one-based slots that grows by one slot whenever an allocation finds no free slot.
     *
     * @param <E> the entity type of the kind
     */
    private static final class GrowingPool<E extends Entity> implements PoolLayout<E> {
        private final @NotNull EntityFactory<? extends E> factory;

        private GrowingPool(@NotNull EntityFactory<? extends E> factory) {
            this.factory = factory;
        }

        @Override
        public @NotNull EntityFactory<? extends E> createFactory(@NotNull SystemContext context) {
            return this.factory;
        }

        @Override
        public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
            return StandardSlotPolicy.REUSE_RECENT;
        }

        @Override
        public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
            return PoolGrowth.ofStep(1, LARGEST_CAPACITY);
        }
    }

    /**
     * Gives a unit its pool index as its mark.
     */
    private static final class IndexMark implements MarkView {
        private final @NotNull Unit unit;

        private IndexMark(@NotNull Unit unit) {
            this.unit = unit;
        }

        @Override
        public boolean isPresent() {
            return true;
        }

        @Override
        public int getMark() {
            return this.unit.getIndex();
        }
    }

    /**
     * Holds one rally point for every unit.
     */
    private static final class FixedRallyPoint implements RallyPointView {
        @Override
        public boolean isPresent() {
            return true;
        }

        @Override
        public int getX() {
            return RALLY_X;
        }

        @Override
        public int getY() {
            return RALLY_Y;
        }
    }

    private static @NotNull Game createDefaultGame(@NotNull UnitType post) {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, 1)
                                                                     .setMaps(setup -> SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));

        builder.getContent().register(post, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 10).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private static @NotNull Game createGrowingGame(@NotNull UnitType post, @NotNull WeaponType bow, @NotNull MotionProfile arrowFlight) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, 1)
                .setPoolCapacity(Projectile.KIND, 1)
                .setPoolLayout(Unit.KIND, new GrowingPool<>(Unit::new))
                .setPoolLayout(Projectile.KIND, new GrowingPool<>(Projectile::new))
                .setMaps(setup -> SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(FLIGHT_TIME, SkirmishScenario.MOTION_MODEL));

        builder.getContent().register(arrowFlight, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, ARROW_SPEED)
                                                                                                   .set(MotionProperties.ACCELERATION, ARROW_SPEED)
                                                                                                   .set(MotionProperties.TURN_RATE, ARROW_TURN_RATE)
                                                                                                   .build());
        builder.getContent().register(bow, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.PROJECTILE, arrowFlight).build());
        builder.getContent().register(post, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 10).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    @Test
    void viewed_player_starts_as_the_local_player_and_changes_apart_from_it() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Player local = view.findLocalPlayer();
        Player other = view.getPlayers().getFirst();

        Assertions.assertNotNull(local);
        Assertions.assertSame(local, view.findViewedPlayer());

        view.setViewedPlayer(other);

        Assertions.assertSame(other, view.findViewedPlayer());
        Assertions.assertSame(local, view.findLocalPlayer(), "the local player stays the commanding player");

        view.setViewedPlayer(null);

        Assertions.assertNull(view.findViewedPlayer(), "no viewed player shows everything");
        Assertions.assertNull(new StandardGameView.Builder(skirmish.getSession().getGame()).build().findViewedPlayer(),
                              "a view without local player starts without viewed player");
    }

    @Test
    void view_shows_players_units_visibility_and_resources_of_the_game() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        SkirmishScenario scenario = skirmish.getScenario();

        skirmish.runTicks(TICKS);

        Player local = view.findLocalPlayer();

        Assertions.assertNotNull(local);
        Assertions.assertEquals(SkirmishSessionScenario.LOCAL_SLOT, local.getIndex());
        Assertions.assertEquals(TICKS, view.getGameTime());
        Assertions.assertEquals(MAP_SIZE, view.getMapWidth());
        Assertions.assertEquals(MAP_SIZE, view.getMapHeight());
        Assertions.assertSame(scenario.getWardens(), view.getPlayerView(local).findFaction());
        Assertions.assertNull(view.getPlayerView(view.getPlayers().get(2)).findFaction());
        Assertions.assertEquals(SkirmishSessionScenario.TEAM_COLORS.get(SkirmishSessionScenario.LOCAL_SLOT), view.getPlayerView(local).getColor());
        Assertions.assertEquals(SkirmishScenario.START_GOLD, view.getResourceAmount(local, scenario.getGold()));

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);

        UnitView scoutView = view.getUnitView(scout);
        CombatView scoutCombat = scoutView.find(UnitFacets.COMBAT);

        Assertions.assertSame(scoutView, view.getUnitView(scout), "one view per unit");
        Assertions.assertSame(local, scoutView.findOwner());
        Assertions.assertTrue(scoutView.isPlaced());
        Assertions.assertTrue(scoutView.getLeft() <= SCOUT_X && scoutView.getRight() >= SCOUT_X);
        Assertions.assertNotNull(scoutCombat);
        Assertions.assertTrue(scoutCombat.getHitPoints() > 0);
        Assertions.assertEquals(scoutCombat.getHitPoints(), scoutCombat.getMaximumHitPoints());
        Assertions.assertTrue(view.getUnits().contains(scout));
        Assertions.assertTrue(view.isVisible(local, SCOUT_X, SCOUT_Y));
        Assertions.assertTrue(view.isUnitVisible(local, scout));
        Assertions.assertFalse(view.isExplored(local, MAP_SIZE - 1, MAP_SIZE - 1));

        List<Unit> all = new ArrayList<>();
        List<Unit> near = new ArrayList<>();

        view.findUnits(0, 0, MAP_SIZE - 1, MAP_SIZE - 1, all);
        view.findUnits(SCOUT_X, SCOUT_Y, SCOUT_X, SCOUT_Y, near);

        Assertions.assertEquals(Set.copyOf(view.getUnits()), Set.copyOf(all), "every unit is placed on the map");
        Assertions.assertEquals(view.getUnits().size(), all.size(), "every unit is found once");
        Assertions.assertEquals(List.of(scout), near);
        Assertions.assertNull(view.findUnitAt(MAP_SIZE / 2, MAP_SIZE / 2));
    }

    @Test
    void a_rally_point_on_an_enemy_unit_stays_where_the_owner_last_saw_the_unit() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Game game = skirmish.getSession().getGame();
        Player local = view.findLocalPlayer();
        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(local);
        Assertions.assertNotNull(scout);

        Unit raider = SkirmishScenario.spawnUnit(game, game.getPlayer(ENEMY_SLOT), skirmish.getScenario().getScout(),
                                                 SCOUT_X + RAIDER_DISTANCE, SCOUT_Y);

        Assertions.assertNotNull(raider);
        Assertions.assertTrue(game.getSystem(RallyPoints.KEY).setRallyTarget(scout, raider).isAllowed());

        skirmish.runTicks(1);

        RallyPointView rallyPoint = view.getUnitView(scout).find(UnitFacets.RALLY_POINT);
        int seenX = raider.getPositionX();
        int seenY = raider.getPositionY();

        Assertions.assertNotNull(rallyPoint);
        Assertions.assertTrue(view.isUnitVisible(local, raider));
        Assertions.assertEquals(seenX, rallyPoint.getX(), "the rally point follows a target the owner sees");
        Assertions.assertEquals(seenY, rallyPoint.getY());

        raider.setPosition(FOGGED_POSITION, FOGGED_POSITION);

        Assertions.assertFalse(view.isUnitVisible(local, raider));
        Assertions.assertTrue(rallyPoint.isPresent());
        Assertions.assertEquals(seenX, rallyPoint.getX(), "the rally point stays where the owner last saw its target");
        Assertions.assertEquals(seenY, rallyPoint.getY());

        raider.setPosition(seenX, seenY);

        Assertions.assertEquals(seenX, rallyPoint.getX());
    }

    @Test
    void view_shows_units_of_a_game_with_only_the_default_systems() {
        UnitType post = new UnitType(ContentId.of("test", "post"));
        Game game = createDefaultGame(post);
        Player local = game.getPlayer(0);
        Unit unit = SkirmishScenario.spawnUnit(game, local, post, SCOUT_X, SCOUT_Y);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local).setResourceKinds(List.of()).setTeamColors(List.of(0)).build();

        Assertions.assertNotNull(unit);

        UnitView unitView = view.getUnitView(unit);

        Assertions.assertTrue(view.isUnitVisible(local, unit));
        Assertions.assertNull(unitView.find(UnitFacets.PRODUCTION), "a game without production has no queue");
        Assertions.assertNull(unitView.find(UnitFacets.COMBAT), "a game without combat has no combat state");
        Assertions.assertNull(unitView.find(UnitFacets.CONSTRUCTION), "a spawned unit is complete");
        Assertions.assertNull(unitView.find(UnitFacets.RALLY_POINT));
        Assertions.assertNull(unitView.find(UnitFacets.CARGO), "a game without cargo system has no cargo");
        Assertions.assertNull(unitView.findOrderType());
    }

    @Test
    void cargo_facet_shows_the_passengers_of_a_container_in_a_game_with_a_cargo_system() {
        SkirmishScenario scenario = new SkirmishScenario();
        GameDefinition definition = scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                            .useSystem(CargoSystem.KEY, context -> new StandardCargoSystem.Builder().build())
                                            .build();
        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();
        Game game = Game.create(definition, setup);
        Player local = game.getPlayer(0);
        Unit scout = SkirmishScenario.spawnUnit(game, local, scenario.getScout(), SCOUT_X, SCOUT_Y);
        Unit keeper = SkirmishScenario.spawnUnit(game, local, scenario.getKeeper(), SCOUT_X + TARGET_SPACING, SCOUT_Y);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local).build();

        Assertions.assertNotNull(scout);
        Assertions.assertNotNull(keeper);
        Assertions.assertTrue(game.getSystem(CargoSystem.KEY).load(keeper, scout));

        CargoView cargo = view.getUnitView(scout).find(UnitFacets.CARGO);

        Assertions.assertNotNull(cargo);
        Assertions.assertEquals(SkirmishScenario.SCOUT_CARGO_CAPACITY, cargo.getCapacity());
        Assertions.assertEquals(SkirmishScenario.WORKER_CARGO_SIZE, cargo.getLoad());
        Assertions.assertEquals(List.of(keeper), cargo.getPassengers());
        Assertions.assertNull(view.getUnitView(keeper).find(UnitFacets.CARGO), "a unit without cargo capacity carries nothing");
    }

    @Test
    void set_facet_should_add_a_game_facet_and_replace_an_engine_facet() {
        UnitType post = new UnitType(ContentId.of("test", "post"));
        Game game = createDefaultGame(post);
        Player local = game.getPlayer(0);
        Unit unit = SkirmishScenario.spawnUnit(game, local, post, SCOUT_X, SCOUT_Y);
        ViewFacet<MarkView> mark = ViewFacet.of("mark", MarkView.class);
        ViewFacet<MarkView> missing = ViewFacet.of("missing", MarkView.class);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local)
                                                          .setFacet(mark, (facetGame, facetUnit) -> new IndexMark(facetUnit))
                                                          .setFacet(missing, (facetGame, facetUnit) -> null)
                                                          .setFacet(UnitFacets.RALLY_POINT, (facetGame, facetUnit) -> new FixedRallyPoint())
                                                          .build();

        Assertions.assertNotNull(unit);

        UnitView unitView = view.getUnitView(unit);
        MarkView unitMark = unitView.find(mark);
        RallyPointView rallyPoint = unitView.find(UnitFacets.RALLY_POINT);

        Assertions.assertNotNull(unitMark);
        Assertions.assertEquals(unit.getIndex(), unitMark.getMark());
        Assertions.assertSame(unitMark, unitView.find(mark), "a facet is created once per unit");
        Assertions.assertNull(unitView.find(missing), "a factory without facet gives none");
        Assertions.assertNotNull(rallyPoint, "the game's factory replaces the engine's");
        Assertions.assertEquals(RALLY_X, rallyPoint.getX());
        Assertions.assertEquals(RALLY_Y, rallyPoint.getY());
    }

    @Test
    void get_dying_units_should_list_a_dying_unit_that_the_units_and_the_unit_search_leave_out() {
        UnitType post = new UnitType(ContentId.of("test", "post"));
        Game game = createDefaultGame(post);
        Player local = game.getPlayer(0);
        Unit unit = SkirmishScenario.spawnUnit(game, local, post, SCOUT_X, SCOUT_Y);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local).build();
        List<Unit> found = new ArrayList<>();

        Assertions.assertNotNull(unit);
        Assertions.assertEquals(List.of(unit), view.getUnits());
        Assertions.assertEquals(List.of(), view.getDyingUnits());

        game.getUnitLifecycle().remove(unit, RemovalCause.DEATH, DYING_TIME);
        view.findUnits(SCOUT_X, SCOUT_Y, SCOUT_X, SCOUT_Y, found);

        UnitView unitView = view.getUnitView(unit);

        Assertions.assertEquals(List.of(), view.getUnits());
        Assertions.assertEquals(List.of(unit), view.getDyingUnits());
        Assertions.assertEquals(List.of(), found, "the unit search never finds a dying unit");
        Assertions.assertNull(view.findUnitAt(SCOUT_X, SCOUT_Y));
        Assertions.assertSame(local, unitView.findOwner(), "a dying unit keeps its owner");
        Assertions.assertSame(post, unitView.findType());
        Assertions.assertEquals(SCOUT_X, unitView.getX());
        Assertions.assertTrue(view.isUnitVisible(local, unit));

        game.getUnitLifecycle().release(unit);

        Assertions.assertEquals(List.of(), view.getDyingUnits());
    }

    @Test
    void the_views_follow_unit_and_projectile_pools_that_grow_after_the_view_was_built() {
        UnitType post = new UnitType(ContentId.of("test", "post"));
        WeaponType bow = new WeaponType(ContentId.of("test", "bow"));
        MotionProfile arrowFlight = new MotionProfile(ContentId.of("test", "arrow-flight"));
        Game game = createGrowingGame(post, bow, arrowFlight);
        Player local = game.getPlayer(0);
        Unit archer = SkirmishScenario.spawnUnit(game, local, post, SCOUT_X, SCOUT_Y);
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(local).build();
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        List<Unit> targets = new ArrayList<>();
        List<Unit> found = new ArrayList<>();

        Assertions.assertNotNull(archer);

        for (int count = 1; count <= GROWN_COUNT; count++) {
            Unit target = SkirmishScenario.spawnUnit(game, game.getPlayer(1), post, SCOUT_X + count * TARGET_SPACING, SCOUT_Y);

            Assertions.assertNotNull(target);
            Assertions.assertNotNull(projectiles.launch(bow, archer, target));

            targets.add(target);
        }

        Unit highest = targets.getLast();

        view.findUnits(0, 0, MAP_TILES * SkirmishScenario.TILE_SIZE, MAP_TILES * SkirmishScenario.TILE_SIZE, found);

        Assertions.assertEquals(GROWN_COUNT + 1, game.getPool(Unit.KIND).getCapacity());
        Assertions.assertEquals(GROWN_COUNT, game.getPool(Projectile.KIND).getCapacity());
        Assertions.assertSame(highest, view.getUnitView(highest).getUnit());
        Assertions.assertSame(game.getPlayer(1), view.getUnitView(highest).findOwner());
        Assertions.assertEquals(GROWN_COUNT + 1, found.size(), "the unit search finds every unit of the grown pool");
        Assertions.assertSame(highest, view.findUnitAt(highest.getPositionX(), highest.getPositionY()));

        List<ProjectileView> flying = view.getProjectiles();
        EntityPool<Projectile> pool = game.getPool(Projectile.KIND);
        int index = 0;

        Assertions.assertEquals(GROWN_COUNT, flying.size());

        for (Projectile projectile = pool.findFirstUsed(); projectile != null; projectile = pool.findNextUsed(projectile)) {
            Assertions.assertSame(projectile, flying.get(index).getProjectile());

            index++;
        }
    }
}

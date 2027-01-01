package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.StandardRequirementSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests how {@link StandardBuildStrategy} picks its builders and sites, without requirements: any own unit on the map that constructs the type,
 * the next site after a refused one, the next builder after one without a free site and, without a builder, a unit that transforms in place,
 * whose running transformation counts as its target type.
 */
final class StandardBuildStrategyTest {
    private static final int MAP_TILES = 40;
    private static final int BASE_POSITION = 300;
    private static final int GOLD = 1000;

    private static final int ENGINEER_EXTENT = 5;
    private static final int ENGINEER_HIT_POINTS = 30;

    private static final int RIG_POSITION = 800;
    private static final int RIG_TIME = 10;

    private static final int CAMP_TILES = 2;
    private static final int CAMP_POSITION = 900;
    private static final int OTHER_CAMP_POSITION = 700;
    private static final int CAPACITY_MARGIN = 20;

    /**
     * The refusal of the sites a test refuses.
     */
    private static final @NotNull ActionVerdict REFUSED = ActionVerdict.ofSiteRefusal("test:refused");

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull UnitType engineer;
    private final @NotNull UnitType rig;
    private final @NotNull UnitType camp;

    private @Nullable Unit refusedBuilder;
    private boolean siteRefused;

    private int refusedX;
    private int refusedY;

    StandardBuildStrategyTest() {
        this.scenario = new SkirmishScenario();
        this.engineer = new UnitType(ContentId.of("test", "engineer"));
        this.rig      = new UnitType(ContentId.of("test", "rig"));
        this.camp     = new UnitType(ContentId.of("test", "camp"));

        this.refusedBuilder = null;
        this.siteRefused    = false;

        this.refusedX = 0;
        this.refusedY = 0;
    }

    @Test
    void a_unit_that_is_no_worker_builds_at_the_next_site_after_the_other_builder_found_none() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        Unit base = this.spawn(game, player, this.scenario.getKeep());
        Unit keeper = this.spawn(game, player, this.scenario.getKeeper());
        Unit engineer = this.spawn(game, player, this.engineer);
        UnitType barracks = this.scenario.getBarracks();
        ComputerContext context = this.createContext(game);
        StandardBuildStrategy strategy = new StandardBuildStrategy();
        MutablePoint firstSite = new MutablePoint();

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getGold(), GOLD);

        Assertions.assertTrue(strategy.findBuildSite(context, barracks, base, engineer, firstSite));

        this.refusedBuilder = keeper;
        this.siteRefused    = true;
        this.refusedX       = firstSite.getX();
        this.refusedY       = firstSite.getY();

        context.refresh();
        strategy.decide(context);

        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);

        Assertions.assertNull(construction.findConstructionType(keeper), "the keeper finds no free site");
        Assertions.assertSame(barracks, construction.findConstructionType(engineer), "any unit that constructs the type builds");
        Assertions.assertFalse(orders.getOrderTargetX(engineer) == firstSite.getX() && orders.getOrderTargetY(engineer) == firstSite.getY(),
                               "the refused site is passed over");
    }

    @Test
    void the_computer_counts_and_orders_no_unit_off_the_map() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        Unit keeper = this.spawn(game, player, this.scenario.getKeeper());
        ComputerContext context = this.createContext(game);

        this.spawn(game, player, this.scenario.getKeep());
        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getGold(), GOLD);
        game.getUnitLifecycle().enterContainer(keeper, null);
        context.refresh();
        new StandardBuildStrategy().decide(context);

        Assertions.assertEquals(0, context.getCount(this.scenario.getKeeper()));
        Assertions.assertNull(game.getSystem(ConstructionSystem.KEY).findConstructionType(keeper));
    }

    @Test
    void a_unit_that_transforms_into_a_building_transforms_in_place_without_a_builder() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        Unit rig = SkirmishScenario.spawnUnit(game, player, this.rig, RIG_POSITION, BASE_POSITION);
        UnitType barracks = this.scenario.getBarracks();
        ComputerContext context = this.createContext(game);

        Assertions.assertNotNull(rig);

        this.spawn(game, player, this.scenario.getKeep());
        context.refresh();
        new StandardBuildStrategy().decide(context);

        Assertions.assertSame(barracks, rig.findType(), "a unit that becomes a structure takes its type at the start");
        Assertions.assertTrue(game.getSystem(TransformationSystem.KEY).isTransforming(rig));

        context.refresh();

        Assertions.assertEquals(1, context.getCount(barracks));
    }

    @Test
    void a_running_transformation_counts_as_its_target_type_and_starts_no_second_one() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit firstCamp = SkirmishScenario.spawnUnit(game, player, this.camp, CAMP_POSITION, BASE_POSITION);
        Unit secondCamp = SkirmishScenario.spawnUnit(game, player, this.camp, CAMP_POSITION, OTHER_CAMP_POSITION);
        UnitType granary = this.scenario.getGranary();
        ComputerContext context = this.createContext(game, CAPACITY_MARGIN);
        StandardBuildStrategy strategy = new StandardBuildStrategy();

        Assertions.assertNotNull(firstCamp);
        Assertions.assertNotNull(secondCamp);

        this.spawn(game, player, this.scenario.getKeep());
        context.refresh();
        strategy.decide(context);

        Assertions.assertTrue(transformations.isTransforming(firstCamp));
        Assertions.assertSame(this.camp, firstCamp.findType(), "a structure that becomes another structure takes its type at the end");

        context.refresh();

        Assertions.assertEquals(1, context.getCount(granary), "the running transformation counts as its target type");

        strategy.decide(context);

        Assertions.assertFalse(transformations.isTransforming(secondCamp), "the running transformation plans the capacity provider");
    }

    private @NotNull Unit spawn(@NotNull Game game, @NotNull Player player, @NotNull UnitType type) {
        Unit unit = SkirmishScenario.spawnUnit(game, player, type, BASE_POSITION, BASE_POSITION);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull ComputerContext createContext(@NotNull Game game) {
        StandardRulesetSettings settings = this.scenario.createSettings().build();

        return new ComputerContext(game, game.getPlayer(0), settings.getComputerSettings());
    }

    private @NotNull ComputerContext createContext(@NotNull Game game, int capacityMargin) {
        StandardRulesetSettings settings = this.scenario.createSettings().build();
        StandardOrders orders = settings.getOrders();
        ComputerSettings computer = new ComputerSettings.Builder(orders.getType(StandardOrder.GATHER), orders.getType(StandardOrder.ATTACK_MOVE))
                .setCapacityMargin(capacityMargin)
                .build();

        return new ComputerContext(game, game.getPlayer(0), computer);
    }

    private @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));
        TypeDefinition<UnitType> engineerDefinition = new TypeDefinition.Builder<>(UnitType.KIND)
                .set(UnitProperties.COLLISION, CollisionShape.box(ENGINEER_EXTENT))
                .set(UnitProperties.FACTION, this.scenario.getWardens())
                .set(UnitProperties.HIT_POINTS, ENGINEER_HIT_POINTS)
                .set(UnitProperties.BUILDS, List.of(this.scenario.getBarracks()))
                .build();

        TypeDefinition<UnitType> rigDefinition = new TypeDefinition.Builder<>(UnitType.KIND)
                .set(UnitProperties.COLLISION, CollisionShape.box(ENGINEER_EXTENT))
                .set(UnitProperties.FACTION, this.scenario.getWardens())
                .set(UnitProperties.HIT_POINTS, ENGINEER_HIT_POINTS)
                .set(UnitProperties.TRANSFORMATIONS, List.of(Transformation.of(this.scenario.getBarracks(), RIG_TIME, ResourceCost.NONE)))
                .build();
        TypeDefinition<UnitType> campDefinition = new TypeDefinition.Builder<>(UnitType.KIND)
                .set(UnitProperties.COLLISION, CollisionShape.box(CAMP_TILES * SkirmishScenario.TILE_SIZE / 2 - 1))
                .set(UnitProperties.FACTION, this.scenario.getWardens())
                .set(UnitProperties.HIT_POINTS, ENGINEER_HIT_POINTS)
                .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                .set(UnitProperties.FOOTPRINT, Footprint.of(CAMP_TILES, CAMP_TILES))
                .set(UnitProperties.TRANSFORMATIONS, List.of(Transformation.of(this.scenario.getGranary(), RIG_TIME, ResourceCost.NONE)))
                .build();

        builder.getContent().register(this.engineer, engineerDefinition);
        builder.getContent().register(this.rig, rigDefinition);
        builder.getContent().register(this.camp, campDefinition);
        builder.useSystem(RequirementSystem.KEY, context -> new StandardRequirementSystem(new DeclarativeRequirements.Builder().build()));
        builder.useSystem(TransformationSystem.KEY, context -> new StandardTransformationSystem());
        builder.addEventListeners((context, events) -> events.addListener(SiteCheckingEvent.TYPE, this::checkSite));

        return Game.create(builder.build(), setup);
    }

    private void checkSite(@NotNull SiteCheckingEvent event) {
        if (event.findBuilder() != null && event.findBuilder() == this.refusedBuilder ||
            this.siteRefused && event.getX() == this.refusedX && event.getY() == this.refusedY) {
            event.setRefusal(REFUSED);
        }
    }
}

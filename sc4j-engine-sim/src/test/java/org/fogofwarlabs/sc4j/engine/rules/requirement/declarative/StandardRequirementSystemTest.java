package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UpgradeProperties;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the built-in checks and the declared conditions of the {@link StandardRequirementSystem}.
 */
final class StandardRequirementSystemTest {
    private static final int PLAYER = 0;
    private static final int UNIT_LIMIT = 4;

    /**
     * The garrison of a unit in a building: an action a mod declares, whose built-in condition needs an acting unit.
     */
    private static final @NotNull RequirementAction<UnitType> GARRISON = new RequirementAction<>("test.garrison", UnitType.KIND,
                                                                                                 StandardRequirementSystemTest::requireActor);

    /**
     * Requires the acting unit to be of the type the check names: a condition a mod declares.
     */
    private static final class SameTypeActorCondition implements RequirementCondition {
        @Override
        public @NotNull RequirementResult test(@NotNull RequirementContext context) {
            return context.findActorType() == context.getType() ? StandardRequirementResult.MET : StandardRequirementResult.WRONG_ACTOR;
        }
    }

    /**
     * Makes everything unavailable while it is locked and leaves the other checks to the declared requirements.
     */
    private static final class LockableRequirementSystem extends StandardRequirementSystem {
        private boolean locked;

        private LockableRequirementSystem(@NotNull DeclarativeRequirements requirements) {
            super(requirements);

            this.locked = false;
        }

        @Override
        public <T extends ContentType> @NotNull RequirementResult check(@NotNull RequirementAction<T> action, @NotNull T type,
                                                                        @NotNull Player player, @Nullable Unit actor) {
            return this.locked ? StandardRequirementResult.UNAVAILABLE : super.check(action, type, player, actor);
        }
    }

    private static @NotNull RequirementResult requireActor(@NotNull RequirementContext context) {
        return context.findActor() != null ? StandardRequirementResult.MET : StandardRequirementResult.WRONG_ACTOR;
    }

    private static @NotNull Unit createUnit(@NotNull Game game, @NotNull UnitType type) {
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(PLAYER), type, 0, 0);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private final @NotNull UnitType worker;
    private final @NotNull UnitType barracks;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType knight;

    private final @NotNull UpgradeType armor;
    private final @NotNull TechType charge;

    private final @NotNull OrderType patrol;

    private final @NotNull GameDefinition.Builder definition;

    StandardRequirementSystemTest() {
        this.worker   = new UnitType(ContentId.of("test", "worker"));
        this.barracks = new UnitType(ContentId.of("test", "barracks"));
        this.soldier  = new UnitType(ContentId.of("test", "soldier"));
        this.knight   = new UnitType(ContentId.of("test", "knight"));

        this.armor  = new UpgradeType(ContentId.of("test", "armor"));
        this.charge = new TechType(ContentId.of("test", "charge"));

        this.patrol = new OrderType(ContentId.of("test", "patrol"));

        this.definition = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_LIMIT);

        this.definition.getContent().register(this.worker);
        this.definition.getContent().register(this.barracks);
        this.definition.getContent().register(this.soldier);
        this.definition.getContent().register(this.knight);
        this.definition.getContent().register(this.armor, new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.MAXIMUM_LEVEL, 1)
                                                                                                        .build());
        this.definition.getContent().register(this.charge);
        this.definition.getContent().register(this.patrol);
    }

    @Test
    void check_should_apply_the_declared_conditions_in_order() {
        DeclarativeRequirements requirements = new DeclarativeRequirements.Builder()
                .requireBuild(this.soldier, Requirement.allOf(new ActorTypeCondition(this.barracks), new CompletedUnitCondition(this.barracks)))
                .requireBuild(this.knight, Requirement.allOf(new AnyOfCondition(new TechResearchedCondition(this.charge),
                                                                                new UpgradeLevelCondition(this.armor, 1))))
                .build();
        Game game = this.createGame(requirements);
        RequirementSystem system = game.getSystem(RequirementSystem.KEY);
        Player player = game.getPlayer(PLAYER);
        Unit worker = createUnit(game, this.worker);
        Unit barracks = createUnit(game, this.barracks);

        Assertions.assertEquals(StandardRequirementResult.WRONG_ACTOR, system.check(RequirementAction.BUILD_UNIT, this.soldier, player, worker));
        Assertions.assertSame(this.barracks,
                              Assertions.assertInstanceOf(MissingUnitResult.class,
                                                          system.check(RequirementAction.BUILD_UNIT, this.soldier, player, barracks)).getUnitType());

        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.barracks, 1);

        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.BUILD_UNIT, this.soldier, player, barracks));
        Assertions.assertEquals(StandardRequirementResult.MISSING_TECH, system.check(RequirementAction.BUILD_UNIT, this.knight, player, null));

        game.getContent().getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, player, this.armor, 1);

        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.BUILD_UNIT, this.knight, player, null));
    }

    @Test
    void check_should_apply_the_declared_conditions_of_every_action() {
        DeclarativeRequirements requirements = new DeclarativeRequirements.Builder()
                .requireUpgrade(this.armor, Requirement.allOf(new CompletedUnitCondition(this.barracks)))
                .requireResearch(this.charge, Requirement.allOf(new CompletedUnitCondition(this.barracks)))
                .requireTechUse(this.charge, Requirement.allOf(new CompletedUnitCondition(this.knight)))
                .requireOrder(this.patrol, Requirement.allOf(new CompletedUnitCondition(this.barracks)))
                .build();
        Game game = this.createGame(requirements);
        RequirementSystem system = game.getSystem(RequirementSystem.KEY);
        Player player = game.getPlayer(PLAYER);

        Assertions.assertInstanceOf(MissingUnitResult.class, system.check(RequirementAction.RESEARCH_UPGRADE, this.armor, player, null));
        Assertions.assertInstanceOf(MissingUnitResult.class, system.check(RequirementAction.RESEARCH_TECH, this.charge, player, null));
        Assertions.assertInstanceOf(MissingUnitResult.class, system.check(RequirementAction.ISSUE_ORDER, this.patrol, player, null));

        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.barracks, 1);

        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.RESEARCH_UPGRADE, this.armor, player, null));
        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.RESEARCH_TECH, this.charge, player, null));
        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.ISSUE_ORDER, this.patrol, player, null));

        game.getContent().getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, player, this.charge, true);

        Assertions.assertSame(this.knight,
                              Assertions.assertInstanceOf(MissingUnitResult.class,
                                                          system.check(RequirementAction.USE_TECH, this.charge, player, null)).getUnitType());

        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.knight, 1);

        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.USE_TECH, this.charge, player, null));
    }

    @Test
    void check_should_run_the_built_in_checks_before_the_declared_ones() {
        Game game = this.createGame(new DeclarativeRequirements.Builder().build());
        RequirementSystem system = game.getSystem(RequirementSystem.KEY);
        Player player = game.getPlayer(PLAYER);

        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, this.worker, false);

        Assertions.assertEquals(StandardRequirementResult.UNAVAILABLE, system.check(RequirementAction.BUILD_UNIT, this.worker, player, null));
        Assertions.assertEquals(StandardRequirementResult.MISSING_TECH, system.check(RequirementAction.USE_TECH, this.charge, player, null));
        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.RESEARCH_TECH, this.charge, player, null));

        game.getContent().getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, player, this.charge, true);
        game.getContent().getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, player, this.armor, 1);

        Assertions.assertEquals(StandardRequirementResult.ALREADY_RESEARCHED,
                                system.check(RequirementAction.RESEARCH_TECH, this.charge, player, null));
        Assertions.assertEquals(StandardRequirementResult.MAXIMUM_LEVEL_REACHED,
                                system.check(RequirementAction.RESEARCH_UPGRADE, this.armor, player, null));
        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.ISSUE_ORDER, this.patrol, player, null));
    }

    @Test
    void check_should_apply_the_built_in_and_declared_conditions_of_a_mod_action() {
        DeclarativeRequirements requirements = new DeclarativeRequirements.Builder()
                .require(GARRISON, this.barracks, Requirement.allOf(new CompletedUnitCondition(this.worker)))
                .require(GARRISON, this.knight, Requirement.allOf(new SameTypeActorCondition()))
                .build();
        Game game = this.createGame(requirements);
        RequirementSystem system = game.getSystem(RequirementSystem.KEY);
        Player player = game.getPlayer(PLAYER);
        Unit soldier = createUnit(game, this.soldier);

        Assertions.assertEquals(StandardRequirementResult.WRONG_ACTOR, system.check(GARRISON, this.barracks, player, null));
        Assertions.assertSame(this.worker,
                              Assertions.assertInstanceOf(MissingUnitResult.class,
                                                          system.check(GARRISON, this.barracks, player, soldier)).getUnitType());
        Assertions.assertEquals(StandardRequirementResult.WRONG_ACTOR, system.check(GARRISON, this.knight, player, soldier));
        Assertions.assertEquals(StandardRequirementResult.MET, system.check(GARRISON, this.knight, player, createUnit(game, this.knight)));
        Assertions.assertEquals(StandardRequirementResult.MET, system.check(GARRISON, this.soldier, player, soldier));
        Assertions.assertEquals(StandardRequirementResult.MET, system.check(RequirementAction.BUILD_UNIT, this.barracks, player, null));

        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.worker, 1);

        Assertions.assertEquals(StandardRequirementResult.MET, system.check(GARRISON, this.barracks, player, soldier));
    }

    @Test
    void a_mod_adds_a_check_of_its_own_before_the_declared_requirements() {
        LockableRequirementSystem system = new LockableRequirementSystem(new DeclarativeRequirements.Builder()
                                                                                 .requireBuild(this.soldier, Requirement.allOf(
                                                                                         new CompletedUnitCondition(this.barracks)))
                                                                                 .build());
        Game game = this.createGame(system);
        Player player = game.getPlayer(PLAYER);

        Assertions.assertInstanceOf(MissingUnitResult.class, system.check(RequirementAction.BUILD_UNIT, this.soldier, player, null));

        system.locked = true;

        Assertions.assertEquals(StandardRequirementResult.UNAVAILABLE, system.check(RequirementAction.BUILD_UNIT, this.soldier, player, null));
    }

    @Test
    void attach_should_reject_a_requirement_of_an_unregistered_type() {
        DeclarativeRequirements requirements = new DeclarativeRequirements.Builder()
                .requireBuild(new UnitType(ContentId.of("test", "unregistered")), Requirement.allOf())
                .build();

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.createGame(requirements));
    }

    private @NotNull Game createGame(@NotNull DeclarativeRequirements requirements) {
        return this.createGame(new StandardRequirementSystem(requirements));
    }

    private @NotNull Game createGame(@NotNull StandardRequirementSystem system) {
        GameDefinition built = this.definition.useSystem(RequirementSystem.KEY, context -> system).build();
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(PLAYER, ControllerKind.HUMAN, Team.of(0), 0, null))
                .build();

        return Game.create(built, setup);
    }
}

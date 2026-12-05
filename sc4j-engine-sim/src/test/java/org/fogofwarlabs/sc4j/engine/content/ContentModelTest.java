package org.fogofwarlabs.sc4j.engine.content;

import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCurve;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.rules.modifier.UpgradeLevelModifier;
import org.fogofwarlabs.sc4j.engine.rules.requirement.*;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.CompletedUnitCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.Requirement;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the content model headless, without a mod: types of every kind registered through the game definition, per-game
 * tables changed by map settings and during the game, an upgrade modifier, a declarative requirement and the state hash.
 */
final class ContentModelTest {
    private static final int FRAME_COUNT = 120;
    private static final int RESEARCH_TICK = 40;
    private static final int TRIGGER_TICK = 80;
    private static final int PLAYER_COUNT = 4;
    private static final int UNIT_LIMIT = 4;
    private static final int HUMAN = 0;
    private static final int ORC = 1;
    private static final @NotNull TargetFilter GROUND_TARGETS = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();

    private static final int FOOTMAN_HIT_POINTS = 60;
    private static final int FOOTMAN_SIGHT_RANGE = 7 * SkirmishScenario.TILE_SIZE;
    private static final int MAP_FOOTMAN_HIT_POINTS = 75;
    private static final int TRIGGER_FOOTMAN_HIT_POINTS = 90;
    private static final int FOOTMAN_ARMOR = 2;
    private static final int FOOTMAN_GOLD = 60;
    private static final int MAP_FOOTMAN_GOLD = 40;

    private final @NotNull ResourceKind gold;
    private final @NotNull Faction humans;
    private final @NotNull Faction orcs;
    private final @NotNull UnitType peasant;
    private final @NotNull UnitType townHall;
    private final @NotNull UnitType barracks;
    private final @NotNull UnitType footman;
    private final @NotNull UnitType grunt;
    private final @NotNull WeaponType sword;
    private final @NotNull MotionProfile walker;
    private final @NotNull VisualType footmanVisual;
    private final @NotNull UpgradeType shields;
    private final @NotNull TechType rally;
    private final @NotNull OrderType attack;
    private final @NotNull SoundType clash;

    ContentModelTest() {
        this.gold          = new ResourceKind(ContentId.of("test", "gold"));
        this.humans        = new Faction(ContentId.of("test", "humans"));
        this.orcs          = new Faction(ContentId.of("test", "orcs"));
        this.peasant       = new UnitType(ContentId.of("test", "peasant"));
        this.townHall      = new UnitType(ContentId.of("test", "town-hall"));
        this.barracks      = new UnitType(ContentId.of("test", "barracks"));
        this.footman       = new UnitType(ContentId.of("test", "footman"));
        this.grunt         = new UnitType(ContentId.of("test", "grunt"));
        this.sword         = new WeaponType(ContentId.of("test", "sword"));
        this.walker        = new MotionProfile(ContentId.of("test", "walker"));
        this.footmanVisual = new VisualType(ContentId.of("test", "footman-visual"));
        this.shields       = new UpgradeType(ContentId.of("test", "shields"));
        this.rally         = new TechType(ContentId.of("test", "rally"));
        this.attack        = new OrderType(ContentId.of("test", "attack"));
        this.clash         = new SoundType(ContentId.of("test", "clash"));
    }

    @Test
    void content_tables_follow_map_settings_research_and_triggers() {
        Game game = this.createGame(FOOTMAN_SIGHT_RANGE);
        GameContent content = game.getContent();
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);
        RequirementSystem requirements = game.getSystem(RequirementSystem.KEY);

        Assertions.assertEquals(PLAYER_COUNT, content.getPlayerTable(UnitType.KIND).getPlayerCount());
        Assertions.assertEquals(MAP_FOOTMAN_HIT_POINTS, units.get(UnitProperties.HIT_POINTS, this.footman));
        Assertions.assertEquals(MAP_FOOTMAN_GOLD, units.get(UnitProperties.COST, this.footman, this.gold));
        Assertions.assertSame(this.humans, units.get(UnitProperties.FACTION, this.footman));
        Assertions.assertSame(this.peasant, content.getDefinition().getDefinition(this.humans).get(FactionProperties.WORKER));
        Assertions.assertSame(this.barracks,
                              Assertions.assertInstanceOf(MissingUnitResult.class, this.checkFootman(game, requirements)).getUnitType());

        this.runTicks(game, FRAME_COUNT);

        int footmanIndex = units.indexOf(this.footman);
        int footmanArmor = units.getColumn(UnitProperties.ARMOR).get(footmanIndex);

        Assertions.assertEquals(TRIGGER_FOOTMAN_HIT_POINTS, units.getColumn(UnitProperties.HIT_POINTS).get(footmanIndex));
        Assertions.assertEquals(FOOTMAN_ARMOR + 1, this.applyArmor(game, game.getPlayer(HUMAN), footmanArmor));
        Assertions.assertEquals(FOOTMAN_ARMOR, this.applyArmor(game, game.getPlayer(ORC), footmanArmor));
        Assertions.assertEquals(StandardRequirementResult.MET, this.checkFootman(game, requirements));
        Assertions.assertEquals(StandardRequirementResult.MAXIMUM_LEVEL_REACHED,
                                requirements.check(RequirementAction.RESEARCH_UPGRADE, this.shields, game.getPlayer(HUMAN), null));
    }

    @Test
    void state_hash_covers_the_content_tables() {
        Game first = this.createGame(FOOTMAN_SIGHT_RANGE);
        Game second = this.createGame(FOOTMAN_SIGHT_RANGE);
        Game other = this.createGame(FOOTMAN_SIGHT_RANGE + 1);

        this.runTicks(first, FRAME_COUNT);
        this.runTicks(second, FRAME_COUNT);
        this.runTicks(other, FRAME_COUNT);

        Assertions.assertEquals(first.computeStateHash(), second.computeStateHash());

        second.getContent().getTable(WeaponType.KIND).set(WeaponProperties.COOLDOWN, this.sword, 1);

        Assertions.assertNotEquals(first.computeStateHash(), second.computeStateHash());
        Assertions.assertNotEquals(first.computeStateHash(), other.computeStateHash());
    }

    private int applyArmor(@NotNull Game game, @NotNull Player player, int armor) {
        StatQuery<UnitType> query = new StatQuery<UnitType>(game).set(player, this.footman, this.footman, null);

        return game.getContentDefinition().getRules().apply(Stat.ARMOR, query, armor);
    }

    private @NotNull RequirementResult checkFootman(@NotNull Game game, @NotNull RequirementSystem requirements) {
        Unit barracks = game.getUnitLifecycle().spawn(game.getPlayer(HUMAN), this.barracks, 0, 0);

        Assertions.assertNotNull(barracks);

        return requirements.check(RequirementAction.BUILD_UNIT, this.footman, game.getPlayer(HUMAN), barracks);
    }

    private @NotNull Game createGame(int footmanSightRange) {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_LIMIT);
        ContentRegistry content = builder.getContent();

        content.register(this.gold);
        content.register(this.humans, new TypeDefinition.Builder<>(Faction.KIND).set(FactionProperties.WORKER, this.peasant)
                                                                                .set(FactionProperties.TOWN_HALL, this.townHall)
                                                                                .add(FactionProperties.RESOURCE_KINDS, this.gold)
                                                                                .add(FactionProperties.START_UNITS, this.townHall)
                                                                                .add(FactionProperties.START_UNITS, this.peasant)
                                                                                .build());
        content.register(this.orcs, new TypeDefinition.Builder<>(Faction.KIND).add(FactionProperties.RESOURCE_KINDS, this.gold).build());
        content.register(this.clash, new TypeDefinition.Builder<>(SoundType.KIND).build());
        content.register(this.footmanVisual, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.FACINGS, 8).build());
        content.register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 4).build());
        content.register(this.shields, new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.FACTION, this.humans)
                                                                                     .set(UpgradeProperties.MAXIMUM_LEVEL, 1)
                                                                                     .set(UpgradeProperties.COST, new LevelCost.Builder()
                                                                                             .set(this.gold, LevelCurve.constant(100))
                                                                                             .build())
                                                                                     .build());
        content.register(this.rally, new TypeDefinition.Builder<>(TechType.KIND).set(TechProperties.FACTION, this.humans).build());
        content.register(this.sword, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, 6)
                                                                                  .set(WeaponProperties.COOLDOWN, 15)
                                                                                  .set(WeaponProperties.TARGETS, GROUND_TARGETS)
                                                                                  .build());
        content.register(this.attack, new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.INTERRUPTIBLE, true).build());
        content.register(this.peasant, this.createUnit(this.humans, 30).add(UnitProperties.TAGS, UnitTag.WORKER).build());
        content.register(this.townHall, this.createUnit(this.humans, 1200).add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                            .add(UnitProperties.TAGS, UnitTag.RESOURCE_DEPOT)
                                            .build());
        content.register(this.barracks, this.createUnit(this.humans, 800).add(UnitProperties.TAGS, UnitTag.STRUCTURE).build());

        TypeDefinition<UnitType> footmanDefinition = this.createUnit(this.humans, FOOTMAN_HIT_POINTS)
                                                         .set(UnitProperties.ARMOR, FOOTMAN_ARMOR)
                                                         .set(UnitProperties.MOTION_PROFILE, this.walker)
                                                         .set(UnitProperties.SIGHT_RANGE, footmanSightRange)
                                                         .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.sword)))
                                                         .set(UnitProperties.COST, ResourceCost.of(this.gold, FOOTMAN_GOLD))
                                                         .set(UnitProperties.VISUAL, this.footmanVisual)
                                                         .build();

        content.register(this.footman, footmanDefinition);
        content.register(this.grunt, this.createUnit(this.orcs, 70).set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.sword))).build());
        content.addModifier(Stat.ARMOR, new UpgradeLevelModifier<>(this.shields, 1, this.footman));

        DeclarativeRequirements requirements = new DeclarativeRequirements.Builder()
                .requireBuild(this.footman, Requirement.allOf(new CompletedUnitCondition(this.barracks)))
                .build();

        builder.useSystem(RequirementSystem.KEY, context -> new DeclarativeRequirementSystem(requirements));
        builder.addTickPhase(game -> {
            int tick = game.getClock().getGameTime();

            if (tick == RESEARCH_TICK) {
                game.getContent().getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, game.getPlayer(HUMAN), this.shields, 1);
                game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.COMPLETED_UNIT_COUNT, game.getPlayer(HUMAN), this.barracks, 1);
            }

            if (tick == TRIGGER_TICK) {
                TypeTable<UnitType> units = game.getContent().getTable(UnitType.KIND);

                units.getColumn(UnitProperties.HIT_POINTS).set(units.indexOf(this.footman), TRIGGER_FOOTMAN_HIT_POINTS);
            }
        });

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(HUMAN, ControllerKind.HUMAN, 0, 0, this.humans))
                .addPlayer(new PlayerSlot(ORC, ControllerKind.COMPUTER, 1, 1, this.orcs))
                .setPlayerCount(PLAYER_COUNT)
                .build();
        Game game = Game.create(builder.build(), setup);

        // Map settings write the tables before the first tick.
        game.getContent().getTable(UnitType.KIND).set(UnitProperties.HIT_POINTS, this.footman, MAP_FOOTMAN_HIT_POINTS);
        game.getContent().getTable(UnitType.KIND).set(UnitProperties.COST, this.footman, this.gold, MAP_FOOTMAN_GOLD);

        return game;
    }

    private @NotNull TypeDefinition.Builder<UnitType> createUnit(@NotNull Faction faction, int hitPoints) {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, faction).set(UnitProperties.HIT_POINTS, hitPoints);
    }

    private void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }
}

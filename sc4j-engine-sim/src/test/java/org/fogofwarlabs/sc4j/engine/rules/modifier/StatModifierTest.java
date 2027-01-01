package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the engine stat modifiers and their application in registration order, a query without subject included.
 */
final class StatModifierTest {
    private static final @NotNull Player OWNER = new Player(1);
    private static final @NotNull Player OTHER = new Player(0);

    private static final int BASE_ARMOR = 1;
    private static final int BASE_DAMAGE = 6;
    private static final int DAMAGE_BONUS = 2;
    private static final int SIGHT_BONUS = 64;
    private static final int DOUBLING = 2;

    private static final int MAXIMUM_LEVEL = 3;
    private static final int BLADES_LEVEL = 3;
    private static final int PLATING_LEVEL = 2;

    private static final int SPEED_BONUS = 5;
    private static final int HIT_POINT_BONUS = 10;

    private static int applyUnitStat(@NotNull Game game, @NotNull Stat<UnitType> stat, @NotNull Player player, @NotNull UnitType type, int value) {
        return applyStat(game, stat, player, type, type, value);
    }

    private static <S extends ContentType> int applyStat(@NotNull Game game, @NotNull Stat<S> stat, @NotNull Player player, @NotNull S subject,
                                                         @NotNull UnitType unitType, int value) {
        return game.getContentDefinition().getRules().apply(stat, new StatQuery<S>(game).set(player, subject, unitType, null), value);
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();
    }


    private final @NotNull UpgradeType plating;
    private final @NotNull UpgradeType blades;
    private final @NotNull TechType optics;

    private final @NotNull UnitType soldier;
    private final @NotNull UnitType scout;
    private final @NotNull WeaponType sword;

    private final GameDefinition.@NotNull Builder definition;
    private final @NotNull ContentRegistry registry;

    StatModifierTest() {
        this.plating = new UpgradeType(ContentId.of("test", "plating"));
        this.blades  = new UpgradeType(ContentId.of("test", "blades"));
        this.optics  = new TechType(ContentId.of("test", "optics"));

        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.scout   = new UnitType(ContentId.of("test", "scout"));
        this.sword   = new WeaponType(ContentId.of("test", "sword"));

        this.definition = new GameDefinition.Builder();
        this.registry   = this.definition.getContent();

        this.registry.register(this.plating,
                               new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.MAXIMUM_LEVEL, MAXIMUM_LEVEL).build());
        this.registry.register(this.blades,
                               new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.MAXIMUM_LEVEL, MAXIMUM_LEVEL).build());
        this.registry.register(this.optics);
        this.registry.register(this.sword, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, BASE_DAMAGE).build());
        this.registry.register(this.soldier,
                               new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.ARMOR, BASE_ARMOR)
                                                                          .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.sword)))
                                                                          .build());
        this.registry.register(this.scout);
    }

    @Test
    void upgrade_modifiers_read_the_levels_of_the_owner() {
        this.registry.addModifier(Stat.ARMOR, new UpgradeLevelModifier<>(this.plating, 1, this.soldier));
        this.registry.addModifier(Stat.WEAPON_DAMAGE, new UpgradeLevelModifier<>(this.blades, DAMAGE_BONUS, this.sword));

        Game game = Game.create(this.definition.build(), createSetup());
        GameContent content = game.getContent();

        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.plating, PLATING_LEVEL);
        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.blades, BLADES_LEVEL);

        Assertions.assertEquals(BASE_ARMOR + PLATING_LEVEL, applyUnitStat(game, Stat.ARMOR, OWNER, this.soldier, BASE_ARMOR));
        Assertions.assertEquals(BASE_ARMOR, applyUnitStat(game, Stat.ARMOR, OTHER, this.soldier, BASE_ARMOR));
        Assertions.assertEquals(BASE_DAMAGE + BLADES_LEVEL * DAMAGE_BONUS,
                                applyStat(game, Stat.WEAPON_DAMAGE, OWNER, this.sword, this.soldier, BASE_DAMAGE));
        Assertions.assertEquals(0, applyUnitStat(game, Stat.ARMOR, OWNER, this.scout, 0));
    }

    @Test
    void modifiers_of_a_stat_apply_in_registration_order() {
        this.registry.addModifier(Stat.SIGHT_RANGE, new TechResearchedModifier<>(this.optics, SIGHT_BONUS, this.scout));
        this.registry.addModifier(Stat.SIGHT_RANGE, (query, value) -> value * DOUBLING);

        Game game = Game.create(this.definition.build(), createSetup());
        GameContent content = game.getContent();

        Assertions.assertEquals(2 * DOUBLING, applyUnitStat(game, Stat.SIGHT_RANGE, OWNER, this.scout, 2));

        content.getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, OWNER, this.optics, true);

        Assertions.assertEquals((2 + SIGHT_BONUS) * DOUBLING, applyUnitStat(game, Stat.SIGHT_RANGE, OWNER, this.scout, 2));
        Assertions.assertEquals(2 * DOUBLING, applyUnitStat(game, Stat.SIGHT_RANGE, OWNER, this.soldier, 2));
    }

    @Test
    void modifiers_belong_to_the_built_definition_and_serve_every_game() {
        StatModifier<UnitType> bonus = (query, value) -> value + SIGHT_BONUS;

        this.registry.addModifier(Stat.SIGHT_RANGE, bonus);

        GameDefinition built = this.definition.build();
        ContentDefinition content = built.getContentDefinition();

        Assertions.assertEquals(List.of(bonus), content.getRules().getModifiers(Stat.SIGHT_RANGE));
        Assertions.assertEquals(List.of(), content.getRules().getModifiers(Stat.ARMOR));
        Assertions.assertEquals(2 + SIGHT_BONUS, applyUnitStat(Game.create(built, createSetup()), Stat.SIGHT_RANGE, OWNER, this.scout, 2));
        Assertions.assertEquals(2 + SIGHT_BONUS, applyUnitStat(Game.create(built, createSetup()), Stat.SIGHT_RANGE, OTHER, this.scout, 2));
        Assertions.assertThrows(IllegalStateException.class, () -> this.registry.addModifier(Stat.SIGHT_RANGE, (query, value) -> value));
    }

    @Test
    void a_modifier_reads_the_state_of_the_game_of_the_query() {
        this.registry.addModifier(Stat.SIGHT_RANGE, (query, value) -> value + query.getGame().getPlayerCount() * SIGHT_BONUS);

        Game game = Game.create(this.definition.build(), createSetup());

        Assertions.assertEquals(2 + game.getPlayerCount() * SIGHT_BONUS, applyUnitStat(game, Stat.SIGHT_RANGE, OWNER, this.scout, 2));
    }

    @Test
    void upgrade_level_modifier_applies_to_selected_unit_types() {
        this.registry.addModifier(Stat.TOP_SPEED, new UpgradeLevelModifier<>(this.plating, SPEED_BONUS, this.scout));
        this.registry.addModifier(Stat.HIT_POINTS, new UpgradeLevelModifier<>(this.plating, HIT_POINT_BONUS));

        Game game = Game.create(this.definition.build(), createSetup());
        GameContent content = game.getContent();

        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.plating, 1);

        Assertions.assertEquals(SPEED_BONUS, applyUnitStat(game, Stat.TOP_SPEED, OWNER, this.scout, 0));
        Assertions.assertEquals(0, applyUnitStat(game, Stat.TOP_SPEED, OWNER, this.soldier, 0));
        Assertions.assertEquals(HIT_POINT_BONUS, applyUnitStat(game, Stat.HIT_POINTS, OWNER, this.soldier, 0));
    }

    @Test
    void a_query_without_subject_gets_only_the_modifiers_of_every_subject() {
        this.registry.addModifier(Stat.WEAPON_DAMAGE, new UpgradeLevelModifier<>(this.blades, DAMAGE_BONUS, this.sword));
        this.registry.addModifier(Stat.WEAPON_DAMAGE, new UpgradeLevelModifier<>(this.plating, 1));

        Game game = Game.create(this.definition.build(), createSetup());
        GameContent content = game.getContent();
        StatQuery<WeaponType> query = new StatQuery<WeaponType>(game).set(OWNER, null, this.scout, null);

        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.plating, PLATING_LEVEL);
        content.getPlayerTable(UpgradeType.KIND).set(PlayerProperties.UPGRADE_LEVEL, OWNER, this.blades, BLADES_LEVEL);

        Assertions.assertNull(query.findSubject());
        Assertions.assertThrows(IllegalStateException.class, query::getSubject);
        Assertions.assertSame(this.scout, query.findUnitType());
        Assertions.assertEquals(BASE_DAMAGE + PLATING_LEVEL, game.getContentDefinition().getRules().apply(Stat.WEAPON_DAMAGE, query, BASE_DAMAGE));
    }
}

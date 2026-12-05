package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the per-game value properties: a game changes the weapon mounts and target filters of its own tables, the combat sees the change, the
 * state hash covers it and a state snapshot restores it, and another game of the definition keeps the definition's values; the any-tag terms of a
 * target filter select a unit with one of their tags and its relation terms select the attacker's own units.
 */
final class ValuePropertyTest {
    private static final int MAP_SIZE = 16;
    private static final int POSITION = 64;
    private static final int NEARBY = 80;

    private final @NotNull SkirmishScenario scenario;

    ValuePropertyTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void a_game_changes_its_weapon_mounts_and_filters_only() throws IOException {
        Game[] games = this.createGames(2);
        Game game = games[0];
        UnitType spearman = this.scenario.getSpearman();
        TypeTable<UnitType> units = game.getContent().getTable(UnitType.KIND);
        List<WeaponMount> mounts = units.get(UnitProperties.WEAPONS, spearman);
        Unit attacker = SkirmishScenario.spawnUnit(game, game.getPlayer(0), spearman, POSITION, POSITION);
        Unit target = SkirmishScenario.spawnUnit(game, game.getPlayer(1), spearman, NEARBY, POSITION);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);

        Assertions.assertNotNull(attacker);
        Assertions.assertNotNull(target);
        Assertions.assertFalse(mounts.isEmpty());
        Assertions.assertTrue(combat.canAttack(attacker, target));

        StateSnapshot snapshot = StateSnapshot.capture(game);
        long hash = game.computeStateHash();
        WeaponType weapon = mounts.getFirst().getWeapon();
        TargetFilter ownOnly = new TargetFilter.Builder().addRelation(TargetRelation.OWN).build();
        TargetFilter original = game.getContent().getTable(WeaponType.KIND).get(WeaponProperties.TARGETS, weapon);

        game.getContent().getTable(WeaponType.KIND).set(WeaponProperties.TARGETS, weapon, ownOnly);

        Assertions.assertFalse(combat.canAttack(attacker, target), "the combat sees the game's filter");
        Assertions.assertNotEquals(hash, game.computeStateHash());
        Assertions.assertSame(original, games[1].getContent().getTable(WeaponType.KIND).get(WeaponProperties.TARGETS, weapon));

        units.set(UnitProperties.WEAPONS, spearman, List.of());

        Assertions.assertEquals(-1, combat.getTargetMount(attacker, target));

        snapshot.restore(game);

        Assertions.assertEquals(mounts.size(), units.get(UnitProperties.WEAPONS, spearman).size());
        Assertions.assertTrue(combat.canAttack(attacker, target));
        Assertions.assertEquals(hash, game.computeStateHash());
    }

    @Test
    void target_filter_terms_select_by_any_tag_and_relation() {
        TargetFilter filter = new TargetFilter.Builder().requireAnyTag(UnitTag.WORKER)
                                                        .requireAnyTag(UnitTag.RESOURCE_DEPOT)
                                                        .addRelation(TargetRelation.OWN)
                                                        .addRelation(TargetRelation.ALLY)
                                                        .setPositionTarget(true)
                                                        .build();
        ContentDefinition definition = this.scenario.createSchema().build();
        TargetFilter.Resolved resolved = filter.resolve(definition);
        TypeTable<UnitType> units = GameContent.create(definition, 1).getTable(UnitType.KIND);

        Assertions.assertTrue(this.matches(resolved, units, this.scenario.getKeeper()));
        Assertions.assertTrue(this.matches(resolved, units, this.scenario.getKeep()));
        Assertions.assertFalse(this.matches(resolved, units, this.scenario.getGranary()));
        Assertions.assertFalse(this.matches(resolved, units, this.scenario.getSpearman()));
        Assertions.assertTrue(resolved.isRelationListed());
        Assertions.assertTrue(resolved.matchesRelation(TargetRelation.OWN));
        Assertions.assertFalse(resolved.matchesRelation(TargetRelation.ENEMY));
        Assertions.assertTrue(resolved.isPositionTarget());
        Assertions.assertFalse(TargetFilter.ANY.resolve(definition).isRelationListed());
    }

    private @NotNull Game @NotNull [] createGames(int count) {
        MapModel map = SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE);
        GameDefinition definition = this.scenario.createDefinition(map).build();
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, this.scenario.getRaiders()))
                .build();
        Game[] games = new Game[count];

        for (int index = 0; index < count; index++) {
            games[index] = Game.create(definition, setup);
        }

        return games;
    }

    private boolean matches(TargetFilter.@NotNull Resolved resolved, @NotNull TypeTable<UnitType> units, @NotNull UnitType type) {
        int row = units.indexOf(type);

        return resolved.matches(units.getColumn(UnitProperties.MOVEMENT_LAYER).get(row), units.getColumn(UnitProperties.TAGS), row);
    }
}

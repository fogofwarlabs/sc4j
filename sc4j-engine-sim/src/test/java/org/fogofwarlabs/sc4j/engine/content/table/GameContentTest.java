package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a {@link GameContent} copies the definitions into writable per-game tables that the state hash covers.
 */
final class GameContentTest {
    private static final int PLAYER_COUNT = 2;
    private static final int SOLDIER_HIT_POINTS = 40;
    private static final int SOLDIER_GOLD = 50;
    private static final int FORT_GOLD = 400;
    private static final int FORT_WOOD = 150;
    private static final int GROUP_FLAGS = 0x15;
    private static final int RAISED_HIT_POINTS = 45;
    private static final int SWORD_DAMAGE = 6;
    private static final int RAISED_SWORD_DAMAGE = 7;
    private static final int MAXIMUM_LEVEL = 3;
    private static final int UNIT_COUNT = 2;
    private static final int LOOKUP_ENTRY = 12;

    /**
     * The registration positions of the types, the indices the content gives them.
     */
    private static final int SOLDIER_INDEX = 0;
    private static final int FORT_INDEX = 1;
    private static final int WOOD_INDEX = 1;
    private static final int RESOURCE_KIND_COUNT = 2;

    private static final @NotNull IntProperty GROUP = new IntProperty("group");
    private static final @NotNull IntProperty DEATHS = new IntProperty("deaths");
    private static final @NotNull IntProperty LOOKUP = new IntProperty("lookup", 0, StateScope.MACHINE);

    private static long hash(@NotNull GameContent content) {
        return hash(content, StateScope.MACHINE);
    }

    private static long hash(@NotNull GameContent content, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        content.contributeStateHash(hash, scope);

        return hash.getValue();
    }

    private static long hashColumn(@NotNull PropertyTable<?> table, @NotNull IntProperty property) {
        StateHash hash = new StateHash();

        table.contributeColumnStateHash(hash, property);

        return hash.getValue();
    }

    private final @NotNull ResourceKind gold;
    private final @NotNull ResourceKind wood;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType fort;
    private final @NotNull WeaponType sword;
    private final @NotNull UpgradeType blades;

    private final @NotNull ContentRegistry registry;

    GameContentTest() {
        this.gold    = new ResourceKind(ContentId.of("test", "gold"));
        this.wood    = new ResourceKind(ContentId.of("test", "wood"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.fort    = new UnitType(ContentId.of("test", "fort"));
        this.sword   = new WeaponType(ContentId.of("test", "sword"));
        this.blades  = new UpgradeType(ContentId.of("test", "blades"));

        this.registry = new ContentRegistry();

        this.registry.addProperty(UnitType.KIND, GROUP);
        this.registry.addPlayerProperty(UnitType.KIND, DEATHS);
        this.registry.addPlayerProperty(UpgradeType.KIND, LOOKUP);

        this.registry.register(this.gold);
        this.registry.register(this.wood);
        this.registry.register(this.blades, new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.MAXIMUM_LEVEL, MAXIMUM_LEVEL)
                                                                                          .build());
        this.registry.register(this.sword, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, SWORD_DAMAGE)
                                                                                        .build());
        this.registry.register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, SOLDIER_HIT_POINTS)
                                                                                        .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.sword)))
                                                                                        .set(UnitProperties.COST, ResourceCost.of(this.gold, SOLDIER_GOLD))
                                                                                        .build());
        this.registry.register(this.fort, new TypeDefinition.Builder<>(UnitType.KIND).add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                     .set(UnitProperties.COST, new ResourceCost.Builder()
                                                                                             .add(this.gold, FORT_GOLD)
                                                                                             .add(this.wood, FORT_WOOD)
                                                                                             .build())
                                                                                     .set(GROUP, GROUP_FLAGS)
                                                                                     .build());
    }

    @Test
    void create_should_copy_definitions_and_resolve_references() {
        GameContent content = GameContent.create(this.registry.build(), PLAYER_COUNT);
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);
        PlayerTable<UpgradeType> upgrades = content.getPlayerTable(UpgradeType.KIND);

        Assertions.assertEquals(2, units.getTypeCount());
        Assertions.assertEquals(SOLDIER_HIT_POINTS, units.get(UnitProperties.HIT_POINTS, this.soldier));
        Assertions.assertEquals(1, units.get(UnitProperties.WEAPONS, this.soldier).size());
        Assertions.assertSame(this.sword, units.get(UnitProperties.WEAPONS, this.soldier).get(0).getWeapon());
        Assertions.assertEquals(List.of(), units.get(UnitProperties.WEAPONS, this.fort));
        Assertions.assertEquals(SOLDIER_GOLD, units.get(UnitProperties.COST, this.soldier, this.gold));
        Assertions.assertEquals(0, units.get(UnitProperties.COST, this.soldier, this.wood));
        Assertions.assertEquals(FORT_WOOD, units.getColumn(UnitProperties.COST).get(FORT_INDEX * RESOURCE_KIND_COUNT + WOOD_INDEX));
        Assertions.assertTrue(units.has(UnitProperties.TAGS, this.fort, UnitTag.STRUCTURE));
        Assertions.assertFalse(units.has(UnitProperties.TAGS, this.soldier, UnitTag.STRUCTURE));
        Assertions.assertEquals(SWORD_DAMAGE, content.getTable(WeaponType.KIND).get(WeaponProperties.DAMAGE, this.sword));
        Assertions.assertEquals(MAXIMUM_LEVEL, upgrades.get(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, new Player(1), this.blades));
        Assertions.assertTrue(content.getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_AVAILABLE, new Player(1), this.fort));
    }

    @Test
    void create_should_reject_a_reference_to_an_unregistered_type() {
        OrderType aim = new OrderType(ContentId.of("test", "aim"));
        TypeDefinition<UnitType> archer = new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.IDLE_ORDER, aim).build();

        this.registry.register(new UnitType(ContentId.of("test", "archer")), archer);

        Assertions.assertThrows(IllegalArgumentException.class, () -> GameContent.create(this.registry.build(), PLAYER_COUNT));
    }

    @Test
    void the_table_lookups_should_refuse_a_kind_the_content_does_not_have() {
        ContentDefinition definition = this.registry.build();
        GameContent content = GameContent.create(definition, PLAYER_COUNT);
        ContentKind<UnitType> later = new ContentKind<>("later", UnitType::new);
        String message = "The content has no kind " + later + ".";

        Assertions.assertEquals(message, Assertions.assertThrows(IllegalArgumentException.class, () -> content.getTable(later)).getMessage());
        Assertions.assertEquals(message, Assertions.assertThrows(IllegalArgumentException.class, () -> content.getPlayerTable(later)).getMessage());
        Assertions.assertEquals(message, Assertions.assertThrows(IllegalArgumentException.class, () -> definition.getTypes(later)).getMessage());
    }

    @Test
    void mod_properties_start_at_their_definition_values_and_are_writable() {
        GameContent content = GameContent.create(this.registry.build(), PLAYER_COUNT);
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);
        IntColumn group = units.getColumn(GROUP);

        Assertions.assertEquals(2, group.getLength());
        Assertions.assertEquals(GROUP_FLAGS, group.get(FORT_INDEX));
        Assertions.assertEquals(0, units.get(GROUP, this.soldier));

        units.set(GROUP, this.soldier, 1);

        Assertions.assertEquals(1, group.get(SOLDIER_INDEX));
    }

    @Test
    void every_game_starts_from_the_definitions() {
        GameContent first = GameContent.create(this.registry.build(), PLAYER_COUNT);
        GameContent second = GameContent.create(this.registry.build(), PLAYER_COUNT);

        first.getTable(UnitType.KIND).set(UnitProperties.HIT_POINTS, this.soldier, RAISED_HIT_POINTS);

        Assertions.assertEquals(RAISED_HIT_POINTS, first.getTable(UnitType.KIND).getColumn(UnitProperties.HIT_POINTS).get(SOLDIER_INDEX));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, second.getTable(UnitType.KIND).getColumn(UnitProperties.HIT_POINTS).get(SOLDIER_INDEX));
    }

    @Test
    void state_hash_covers_type_and_player_tables_of_engine_and_mod_properties() {
        GameContent content = GameContent.create(this.registry.build(), PLAYER_COUNT);
        PlayerTable<UpgradeType> upgrades = content.getPlayerTable(UpgradeType.KIND);
        long initial = hash(content);

        content.getTable(UnitType.KIND).set(UnitProperties.HIT_POINTS, this.soldier, RAISED_HIT_POINTS);

        Assertions.assertNotEquals(initial, hash(content));

        content.getTable(UnitType.KIND).set(UnitProperties.HIT_POINTS, this.soldier, SOLDIER_HIT_POINTS);

        Assertions.assertEquals(initial, hash(content));

        upgrades.set(PlayerProperties.UPGRADE_LEVEL, new Player(1), this.blades, 1);

        Assertions.assertNotEquals(initial, hash(content));

        upgrades.set(PlayerProperties.UPGRADE_LEVEL, new Player(1), this.blades, 0);

        Assertions.assertEquals(initial, hash(content));

        content.getTable(UnitType.KIND).getColumn(GROUP).set(SOLDIER_INDEX, 1);

        Assertions.assertNotEquals(initial, hash(content));
    }

    @Test
    void state_hash_recomputes_a_table_digest_after_every_kind_of_write() {
        GameContent content = GameContent.create(this.registry.build(), PLAYER_COUNT);
        IntColumn group = content.getTable(UnitType.KIND).getColumn(GROUP);
        PlayerTable<UnitType> units = content.getPlayerTable(UnitType.KIND);
        long initial = hash(content);

        Assertions.assertEquals(initial, hash(content));

        group.set(FORT_INDEX, GROUP_FLAGS + 1);

        Assertions.assertNotEquals(initial, hash(content));

        group.set(FORT_INDEX, GROUP_FLAGS);

        Assertions.assertEquals(initial, hash(content));

        units.set(PlayerProperties.COMPLETED_UNIT_COUNT, new Player(0), this.fort, 1);

        Assertions.assertNotEquals(initial, hash(content));

        units.set(PlayerProperties.COMPLETED_UNIT_COUNT, new Player(0), this.fort, 0);

        Assertions.assertEquals(initial, hash(content));

        content.getTable(WeaponType.KIND).set(WeaponProperties.DAMAGE, this.sword, RAISED_SWORD_DAMAGE);

        Assertions.assertNotEquals(initial, hash(content));

        content.getTable(WeaponType.KIND).set(WeaponProperties.DAMAGE, this.sword, SWORD_DAMAGE);

        Assertions.assertEquals(initial, hash(content));
    }

    @Test
    void compute_column_state_hash_should_hash_the_column_alone_after_every_write() {
        GameContent content = GameContent.create(this.registry.build(), PLAYER_COUNT);
        TypeTable<UnitType> units = content.getTable(UnitType.KIND);
        long initial = units.computeColumnStateHash(GROUP);

        Assertions.assertTrue(units.getColumnProperties().contains(GROUP));
        Assertions.assertEquals(hashColumn(units, GROUP), initial);

        units.getColumn(GROUP).set(FORT_INDEX, GROUP_FLAGS + 1);

        Assertions.assertEquals(hashColumn(units, GROUP), units.computeColumnStateHash(GROUP));
        Assertions.assertNotEquals(initial, units.computeColumnStateHash(GROUP));

        units.getColumn(GROUP).set(FORT_INDEX, GROUP_FLAGS);
        hash(content);

        Assertions.assertEquals(initial, units.computeColumnStateHash(GROUP), "the digest keeps the hash of each column");
    }

    @Test
    void player_table_holds_engine_and_mod_per_player_properties_player_major() {
        GameContent content = GameContent.create(this.registry.build(), PLAYER_COUNT);
        PlayerTable<UnitType> units = content.getPlayerTable(UnitType.KIND);
        IntColumn deaths = units.getColumn(DEATHS);
        long initial = hash(content);

        Assertions.assertEquals(PLAYER_COUNT * 2, deaths.getLength());

        units.set(PlayerProperties.UNIT_COUNT, new Player(1), this.fort, UNIT_COUNT);

        Assertions.assertEquals(UNIT_COUNT, units.getColumn(PlayerProperties.UNIT_COUNT).get(units.getTypeCount() + FORT_INDEX));
        Assertions.assertEquals(0, units.get(PlayerProperties.COMPLETED_UNIT_COUNT, new Player(1), this.fort));
        Assertions.assertNotEquals(initial, hash(content));

        units.set(PlayerProperties.UNIT_COUNT, new Player(1), this.fort, 0);

        Assertions.assertEquals(initial, hash(content));

        deaths.set(0, UNIT_COUNT);

        Assertions.assertEquals(UNIT_COUNT, units.get(DEATHS, new Player(0), this.soldier));
        Assertions.assertNotEquals(initial, hash(content));

        deaths.set(0, 0);

        Assertions.assertEquals(initial, hash(content));
    }

    @Test
    void shared_state_hash_leaves_a_machine_column_out_and_the_full_hash_holds_it() {
        GameContent content = GameContent.create(this.registry.build(), PLAYER_COUNT);
        PlayerTable<UpgradeType> upgrades = content.getPlayerTable(UpgradeType.KIND);
        long shared = hash(content, StateScope.SHARED);
        long full = hash(content, StateScope.MACHINE);

        Assertions.assertTrue(content.hasMachineState());
        Assertions.assertTrue(upgrades.hasMachineState());
        Assertions.assertFalse(content.getTable(UpgradeType.KIND).hasMachineState());
        Assertions.assertEquals(full, hash(content));

        upgrades.set(LOOKUP, new Player(1), this.blades, LOOKUP_ENTRY);

        Assertions.assertEquals(shared, hash(content, StateScope.SHARED));
        Assertions.assertNotEquals(full, hash(content, StateScope.MACHINE));

        upgrades.set(PlayerProperties.UPGRADE_LEVEL, new Player(1), this.blades, 1);

        Assertions.assertNotEquals(shared, hash(content, StateScope.SHARED));

        upgrades.set(PlayerProperties.UPGRADE_LEVEL, new Player(1), this.blades, 0);
        upgrades.set(LOOKUP, new Player(1), this.blades, 0);

        Assertions.assertEquals(shared, hash(content, StateScope.SHARED));
        Assertions.assertEquals(full, hash(content, StateScope.MACHINE));
    }

    @Test
    void content_of_the_engine_types_alone_hashes_the_same_until_a_table_changes() {
        GameContent first = GameContent.create(new ContentRegistry().build(), PLAYER_COUNT);
        GameContent second = GameContent.create(new ContentRegistry().build(), PLAYER_COUNT);
        long initial = hash(first);

        Assertions.assertEquals(initial, hash(second));

        second.getTable(MovementLayer.KIND).set(MovementLayerProperties.COLLISION, MovementLayer.AIR, true);

        Assertions.assertNotEquals(initial, hash(second));
    }
}

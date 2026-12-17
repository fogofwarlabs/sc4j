package org.fogofwarlabs.sc4j.engine.content.registry;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UpgradeProperties;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the registration of content kinds, properties and types and their freeze into a {@link ContentDefinition}.
 */
final class ContentRegistryTest {
    private static final int SOLDIER_HIT_POINTS = 40;
    private static final int ARCHER_HIT_POINTS = 30;
    private static final int PORTRAIT_FRAMES = 12;
    private static final int DEFAULT_PORTRAIT_FRAMES = 1;
    private static final int UPGRADE_MAXIMUM_LEVEL = 3;
    private static final int RANK = 2;

    private static final @NotNull IntProperty FRAMES = new IntProperty("frames", DEFAULT_PORTRAIT_FRAMES);
    private static final @NotNull ReferenceProperty<Portrait> PORTRAIT = new ReferenceProperty<>("portrait", Portrait.KIND);
    private static final @NotNull IntProperty PLAYER_RANK = new IntProperty("rank");

    /**
     * Identifies one portrait, the identity of the kind a mod adds in these tests.
     */
    private static final class Portrait extends ContentType {
        private static final @NotNull ContentKind<Portrait> KIND = new ContentKind<>("portraits", Portrait::new);

        private Portrait(@NotNull ContentId id) {
            super(id);
        }


        /**
         * @return the kind of the identity, which names the registry it belongs to in a content
         */
        @Override
        public @NotNull ContentKind<Portrait> getKind() {
            return KIND;
        }
    }

    @Test
    void engine_stats_come_first_in_every_content() {
        ContentRegistry first = new ContentRegistry();
        ContentRegistry second = new ContentRegistry();
        Stat<UnitType> modStat = first.register(new Stat<>(ContentId.of("test", "mod-stat"), UnitType.KIND));

        Assertions.assertEquals(Stat.getEngineStats(), second.getTypes(Stat.KIND).getTypes());
        Assertions.assertEquals(Stat.getEngineStats().size(), first.getTypes(Stat.KIND).indexOf(modStat));

        first.addModifier(modStat, (query, value) -> value + 1);

        Assertions.assertEquals(1, first.build().getRules().getModifiers(modStat).size());
        Assertions.assertEquals(0, first.build().getRules().getModifiers(Stat.ARMOR).size());
    }

    @Test
    void one_identity_has_the_index_of_each_definition_that_registers_it() {
        UnitType soldier = new UnitType(ContentId.of("test", "soldier"));
        UnitType archer = new UnitType(ContentId.of("test", "archer"));
        ContentRegistry first = new ContentRegistry();
        ContentRegistry second = new ContentRegistry();

        first.register(soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, SOLDIER_HIT_POINTS).build());
        first.register(archer, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, ARCHER_HIT_POINTS).build());
        second.register(archer, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, ARCHER_HIT_POINTS).build());
        second.register(soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, SOLDIER_HIT_POINTS).build());

        ContentDefinition firstDefinition = first.build();
        ContentDefinition secondDefinition = second.build();
        TypeTable<UnitType> firstTable = GameContent.create(firstDefinition, 1).getTable(UnitType.KIND);
        TypeTable<UnitType> secondTable = GameContent.create(secondDefinition, 1).getTable(UnitType.KIND);

        Assertions.assertEquals(0, firstDefinition.getTypes(UnitType.KIND).indexOf(soldier));
        Assertions.assertEquals(1, secondDefinition.getTypes(UnitType.KIND).indexOf(soldier));
        Assertions.assertEquals(1, firstDefinition.requireIndex(archer));
        Assertions.assertEquals(0, secondDefinition.requireIndex(archer));
        Assertions.assertSame(soldier, secondDefinition.getTypes(UnitType.KIND).get(ContentId.of("test", "soldier")));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, firstTable.get(UnitProperties.HIT_POINTS, soldier));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, secondTable.get(UnitProperties.HIT_POINTS, soldier));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, firstTable.getColumn(UnitProperties.HIT_POINTS).get(0));
        Assertions.assertEquals(SOLDIER_HIT_POINTS, secondTable.getColumn(UnitProperties.HIT_POINTS).get(1));
        Assertions.assertEquals(1, secondTable.indexOf(soldier));
        Assertions.assertThrows(IllegalArgumentException.class, () -> firstDefinition.getTypes(Faction.KIND).get(ContentId.of("test", "soldier")));
    }

    @Test
    void a_mod_kind_and_mod_properties_get_tables_like_the_engine_ones() {
        ContentRegistry registry = new ContentRegistry();
        Portrait captain = new Portrait(ContentId.of("test", "captain"));
        Portrait plain = new Portrait(ContentId.of("test", "plain"));
        UnitType soldier = new UnitType(ContentId.of("test", "soldier"));

        registry.addKind(Portrait.KIND);
        registry.addProperty(Portrait.KIND, FRAMES);
        registry.addProperty(UnitType.KIND, PORTRAIT);
        registry.addPlayerProperty(UnitType.KIND, PLAYER_RANK);

        registry.register(captain, new TypeDefinition.Builder<>(Portrait.KIND).set(FRAMES, PORTRAIT_FRAMES).build());
        registry.register(plain);
        registry.register(soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(PORTRAIT, captain).build());

        GameContent content = GameContent.create(registry.build(), 2);
        TypeTable<Portrait> portraits = content.getTable(Portrait.KIND);
        PlayerTable<UnitType> units = content.getPlayerTable(UnitType.KIND);
        IntColumn ranks = units.getColumn(PLAYER_RANK);

        units.set(PLAYER_RANK, new Player(1), soldier, RANK);

        Assertions.assertSame(Portrait.KIND, registry.build().findKind("portraits"));
        Assertions.assertEquals(PORTRAIT_FRAMES, portraits.get(FRAMES, captain));
        Assertions.assertEquals(DEFAULT_PORTRAIT_FRAMES, portraits.get(FRAMES, plain));
        Assertions.assertSame(captain, content.getTable(UnitType.KIND).get(PORTRAIT, soldier));
        Assertions.assertEquals(RANK, ranks.get(units.getTypeCount() + units.indexOf(soldier)));
        Assertions.assertEquals(0, units.get(PLAYER_RANK, new Player(0), soldier));
    }

    @Test
    void add_property_should_give_a_property_the_same_position_in_every_content_or_reject_it() {
        IntProperty first = new IntProperty("first");
        IntProperty second = new IntProperty("second");
        ContentRegistry registry = new ContentRegistry();
        ContentRegistry same = new ContentRegistry();
        ContentRegistry other = new ContentRegistry();

        registry.addProperty(UnitType.KIND, first);
        registry.addProperty(UnitType.KIND, second);
        same.addProperty(UnitType.KIND, first);
        same.addProperty(UnitType.KIND, second);

        Assertions.assertEquals(registry.getProperties(UnitType.KIND).indexOf(first), first.getIndex());
        Assertions.assertEquals(first.getIndex() + 1, second.getIndex());
        Assertions.assertEquals(same.getProperties(UnitType.KIND).indexOf(second), second.getIndex());
        Assertions.assertThrows(IllegalArgumentException.class, () -> other.addProperty(UnitType.KIND, second));
        Assertions.assertEquals(TypeProperty.NO_INDEX, new IntProperty("unregistered").getIndex());
    }

    @Test
    void a_per_player_property_starts_at_the_values_of_its_source() {
        ContentRegistry registry = new ContentRegistry();
        UpgradeType armor = registry.register(new UpgradeType(ContentId.of("test", "armor")),
                                              new TypeDefinition.Builder<>(UpgradeType.KIND).set(UpgradeProperties.MAXIMUM_LEVEL, UPGRADE_MAXIMUM_LEVEL)
                                                                                            .build());
        PlayerTable<UpgradeType> upgrades = GameContent.create(registry.build(), 2).getPlayerTable(UpgradeType.KIND);

        Assertions.assertEquals(UPGRADE_MAXIMUM_LEVEL, upgrades.get(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, new Player(0), armor));
        Assertions.assertEquals(UPGRADE_MAXIMUM_LEVEL, upgrades.get(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, new Player(1), armor));
        Assertions.assertEquals(0, upgrades.get(PlayerProperties.UPGRADE_LEVEL, new Player(1), armor));
    }

    @Test
    void build_should_freeze_every_registry_and_close_the_registration() {
        ContentRegistry registry = new ContentRegistry();

        registry.register(new UnitType(ContentId.of("test", "soldier")));

        ContentDefinition definition = registry.build();

        Assertions.assertSame(definition, registry.build());
        Assertions.assertEquals(1, definition.getTypes(UnitType.KIND).getCount());
        Assertions.assertTrue(definition.getTypes(UnitType.KIND).isFrozen());
        Assertions.assertTrue(definition.getTypes(Stat.KIND).isFrozen());
        Assertions.assertThrows(IllegalStateException.class, () -> registry.register(new UnitType(ContentId.of("test", "late"))));
        Assertions.assertThrows(IllegalStateException.class, () -> registry.setAnimations(AnimationLibrary.EMPTY));
        Assertions.assertThrows(IllegalStateException.class, () -> registry.addKind(Portrait.KIND));
    }

    @Test
    void registrations_should_reject_invalid_kinds_properties_and_definitions() {
        ContentRegistry registry = new ContentRegistry();
        UnitType soldier = new UnitType(ContentId.of("test", "soldier"));

        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.addKind(UnitType.KIND));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.addKind(new ContentKind<>("units", UnitType::new)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.addProperty(Portrait.KIND, FRAMES));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.addProperty(UnitType.KIND, new IntProperty("hitPoints")));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.register(new Portrait(ContentId.of("test", "captain"))));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> registry.addModifier(new Stat<>(ContentId.of("test", "unregistered"), UnitType.KIND), (query, value) -> value));

        registry.register(soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(FRAMES, PORTRAIT_FRAMES).build());

        Assertions.assertThrows(IllegalArgumentException.class, registry::build);
    }
}

package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackManifest;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashTargets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Tests that the content definitions of an engine standard data pack read through the content schema, including a mod's kind and properties,
 * and that broken content files fail.
 */
final class PackContentReaderTest {
    private static final @NotNull String RESOURCE_ROOT = "packs/valley";
    private static final @NotNull String CONTENT_MANIFEST = "{\"format\": 1, \"namespace\": \"test\", \"content\": \"content.json\"}";

    private static final @NotNull IntProperty FRAMES = new IntProperty("frames");
    private static final @NotNull ReferenceProperty<Portrait> PORTRAIT = new ReferenceProperty<>("portrait", Portrait.KIND);
    private static final int CAPTAIN_FRAMES = 12;

    /**
     * Identifies one portrait, of the kind a mod adds.
     */
    private static final class Portrait extends ContentType {
        private static final @NotNull ContentKind<Portrait> KIND = new ContentKind<>("portraits", Portrait::new);

        private Portrait(@NotNull ContentId id) {
            super(id);
        }

        @Override
        public @NotNull ContentKind<Portrait> getKind() {
            return KIND;
        }
    }

    @Test
    void read_should_define_every_kind_of_a_pack_in_class_loader_resources() throws IOException {
        ContentRegistry registry = new ContentRegistry();
        PackContent content;

        try (PackAssets pack = PackAssets.openResources(PackContentReaderTest.class.getClassLoader(), RESOURCE_ROOT)) {
            content = PackContentReader.read(pack, registry);
        }

        content.register(registry);

        ContentDefinition definition = registry.build();
        UnitType farmer = content.require(UnitType.KIND, ContentId.of("test", "farmer"));
        UnitType hall = content.require(UnitType.KIND, ContentId.of("test", "hall"));
        OrderType idle = content.require(OrderType.KIND, ContentId.of("test", "idle"));
        UpgradeType sharpening = content.require(UpgradeType.KIND, ContentId.of("test", "sharpening"));
        ResourceKind gold = content.require(ResourceKind.KIND, ContentId.of("test", "gold"));
        ResourceKind wood = content.require(ResourceKind.KIND, ContentId.of("test", "wood"));
        TypeDefinition<UnitType> farmerDefinition = definition.getDefinition(farmer);
        TypeDefinition<UnitType> mineDefinition = definition.getDefinition(content.require(UnitType.KIND, ContentId.of("test", "mine")));
        TypeDefinition<Faction> valley = definition.getDefinition(content.require(Faction.KIND, ContentId.of("test", "valley")));
        TypeDefinition<WeaponType> sling = definition.getDefinition(definition.getTypes(WeaponType.KIND).get(1));
        TypeDefinition<UpgradeType> sharpeningDefinition = definition.getDefinition(sharpening);
        UnitTag mounted = content.require(UnitTag.KIND, ContentId.of("test", "mounted"));
        MovementLayer water = content.require(MovementLayer.KIND, ContentId.of("test", "water"));
        CapacityKind supply = content.require(CapacityKind.KIND, ContentId.of("test", "supply"));
        TypeDefinition<UnitType> slingerDefinition = definition.getDefinition(content.require(UnitType.KIND, ContentId.of("test", "slinger")));
        TypeDefinition<WeaponType> fork = definition.getDefinition(definition.getTypes(WeaponType.KIND).get(0));
        GameContent game = GameContent.create(definition, 1);
        TypeTable<UnitType> units = game.getTable(UnitType.KIND);

        Assertions.assertEquals(List.of("gold", "wood"), content.getTypes(ResourceKind.KIND).stream().map(type -> type.getId().getName()).toList());
        Assertions.assertEquals(List.of("mine", "farmer", "hall", "barn", "slinger"),
                                content.getTypes(UnitType.KIND).stream().map(type -> type.getId().getName()).toList());
        Assertions.assertEquals(40, farmerDefinition.get(UnitProperties.HIT_POINTS));
        Assertions.assertEquals(CollisionShape.box(6), units.get(UnitProperties.COLLISION, farmer));
        Assertions.assertEquals(50, units.get(UnitProperties.COST, farmer, gold));
        Assertions.assertEquals(1, units.get(UnitProperties.CAPACITY_USED, farmer, supply));
        Assertions.assertSame(idle, units.get(UnitProperties.IDLE_ORDER, farmer));
        Assertions.assertEquals(Set.of(UnitTag.WORKER), farmerDefinition.get(UnitProperties.TAGS));
        Assertions.assertEquals(CollisionShape.box(31, 30, 32, 29), mineDefinition.get(UnitProperties.COLLISION));
        Assertions.assertEquals(Footprint.of(2, 2), mineDefinition.get(UnitProperties.FOOTPRINT));
        Assertions.assertEquals(Set.of(UnitTag.STRUCTURE, UnitTag.RESOURCE_CONTAINER), mineDefinition.get(UnitProperties.TAGS));
        Assertions.assertEquals(50, units.get(UnitProperties.COST, hall, wood));
        Assertions.assertEquals(10, units.get(UnitProperties.CAPACITY_PROVIDED, hall, supply));
        Assertions.assertTrue(units.has(UnitProperties.TAGS, hall, UnitTag.RESOURCE_DEPOT));
        Assertions.assertTrue(definition.getDefinition(supply).get(CapacityKindProperties.PER_FACTION));
        Assertions.assertEquals(8, game.getTable(ResourceKind.KIND).get(ResourceKindProperties.GATHER_AMOUNT, gold));
        Assertions.assertEquals(24, game.getTable(ResourceKind.KIND).get(ResourceKindProperties.GATHER_TIME, gold));
        Assertions.assertEquals(1, game.getTable(ResourceKind.KIND).get(ResourceKindProperties.GATHER_AMOUNT, wood));
        Assertions.assertFalse(game.getTable(MovementLayer.KIND).get(MovementLayerProperties.COLLISION, water));
        Assertions.assertTrue(game.getTable(MovementLayer.KIND).get(MovementLayerProperties.PATHING, water));
        Assertions.assertEquals(UnitTag.getEngineTags().size(), definition.getTypes(UnitTag.KIND).indexOf(mounted));
        Assertions.assertSame(farmer, valley.get(FactionProperties.WORKER));
        Assertions.assertSame(hall, valley.get(FactionProperties.TOWN_HALL));
        Assertions.assertSame(content.require(UnitType.KIND, ContentId.of("test", "barn")), valley.get(FactionProperties.CAPACITY_PROVIDER));
        Assertions.assertEquals(List.of(farmer, farmer), valley.get(FactionProperties.START_UNITS));
        Assertions.assertEquals(Set.of(MovementLayer.GROUND), fork.get(WeaponProperties.TARGETS).getLayers());
        Assertions.assertEquals(Set.of(mounted), fork.get(WeaponProperties.TARGETS).getExcludedTags());
        Assertions.assertEquals(2, sling.get(WeaponProperties.DAMAGE_FACTOR));
        Assertions.assertFalse(sling.get(WeaponProperties.HOMING));
        Assertions.assertEquals(3, sling.get(WeaponProperties.SPLASH).getRingCount());
        Assertions.assertEquals(12, sling.get(WeaponProperties.SPLASH).getRadius(2));
        Assertions.assertEquals(50, sling.get(WeaponProperties.SPLASH).getPercent(1));
        Assertions.assertSame(SplashTargets.ALL, sling.get(WeaponProperties.SPLASH_TARGETS));
        Assertions.assertEquals(Set.of(MovementLayer.GROUND), sling.get(WeaponProperties.TARGETS).getLayers());
        Assertions.assertSame(definition.getTypes(MotionProfile.KIND).get(1), sling.get(WeaponProperties.PROJECTILE));
        Assertions.assertEquals(Set.of(mounted), slingerDefinition.get(UnitProperties.TAGS));
        Assertions.assertEquals(2, slingerDefinition.get(UnitProperties.WEAPONS).size());
        Assertions.assertNull(slingerDefinition.get(UnitProperties.WEAPONS).get(0).findTargets());
        Assertions.assertEquals(Set.of(water), slingerDefinition.get(UnitProperties.WEAPONS).get(1).findTargets().getLayers());
        Assertions.assertEquals(3, sharpeningDefinition.get(UpgradeProperties.MAXIMUM_LEVEL));
        Assertions.assertEquals(100, sharpeningDefinition.get(UpgradeProperties.COST).getAmount(gold, 1));
        Assertions.assertEquals(150, sharpeningDefinition.get(UpgradeProperties.COST).getAmount(gold, 2));
        Assertions.assertEquals(720, sharpeningDefinition.get(UpgradeProperties.TIME).getValue(2));
        Assertions.assertTrue(definition.getDefinition(content.require(OrderType.KIND, ContentId.of("test", "guard")))
                                        .get(OrderProperties.QUEUEABLE));
        Assertions.assertEquals(400, definition.getDefinition(content.require(TechType.KIND, ContentId.of("test", "stilts")))
                                               .get(TechProperties.RESEARCH_TIME));
        Assertions.assertEquals(1, definition.getTypes(SoundType.KIND).getCount());
        Assertions.assertNotNull(content.getRequirements());
        Assertions.assertThrows(IllegalArgumentException.class, () -> content.require(UnitType.KIND, ContentId.of("test", "knight")));
    }

    @Test
    void read_should_read_a_kind_and_properties_a_mod_registers(@TempDir @NotNull Path directory) throws IOException {
        ContentRegistry registry = new ContentRegistry();
        PackContent content;

        registry.addKind(Portrait.KIND);
        registry.addProperty(Portrait.KIND, FRAMES);
        registry.addProperty(UnitType.KIND, PORTRAIT);
        Files.writeString(directory.resolve(PackManifest.FILE_NAME), CONTENT_MANIFEST);
        Files.writeString(directory.resolve("content.json"), "{\"format\": 1, \"portraits\": {\"captain\": {\"frames\": 12}}," +
                                                             " \"units\": {\"soldier\": {\"hitPoints\": 40, \"portrait\": \"captain\"}}}");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(directory))) {
            content = PackContentReader.read(pack, registry);
        }

        content.register(registry);

        Portrait captain = content.require(Portrait.KIND, ContentId.of("test", "captain"));
        UnitType soldier = content.require(UnitType.KIND, ContentId.of("test", "soldier"));
        GameContent game = GameContent.create(registry.build(), 1);

        Assertions.assertEquals(CAPTAIN_FRAMES, game.getTable(Portrait.KIND).get(FRAMES, captain));
        Assertions.assertSame(captain, game.getTable(UnitType.KIND).get(PORTRAIT, soldier));
    }

    @Test
    void read_should_resolve_ids_of_types_registered_before(@TempDir @NotNull Path directory) throws IOException {
        ContentRegistry registry = new ContentRegistry();
        OrderType patrol = registry.register(new OrderType(ContentId.of("test", "patrol")));
        PackContent content;

        Files.writeString(directory.resolve(PackManifest.FILE_NAME), CONTENT_MANIFEST);
        Files.writeString(directory.resolve("content.json"), "{\"format\": 1, \"units\": {\"guard\": {\"idleOrder\": \"patrol\"}}}");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(directory))) {
            content = PackContentReader.read(pack, registry);
        }

        UnitType guard = content.require(UnitType.KIND, ContentId.of("test", "guard"));

        Assertions.assertSame(patrol, content.getDefinition(guard).get(UnitProperties.IDLE_ORDER));
    }

    @Test
    void read_should_reject_unknown_fields_ids_and_formats(@TempDir @NotNull Path directory) throws IOException {
        this.assertBroken(directory.resolve("field"), "{\"format\": 1, \"units\": {\"a\": {\"speed\": 3}}}", "units.a.speed");
        this.assertBroken(directory.resolve("kind"), "{\"format\": 1, \"races\": {}}", "races");
        this.assertBroken(directory.resolve("library"), "{\"format\": 1, \"animationSets\": [\"ghost\"]}", "ghost");
        this.assertBroken(directory.resolve("id"), "{\"format\": 1, \"units\": {\"a\": {\"faction\": \"elves\"}}}", "elves");
        this.assertBroken(directory.resolve("order"), "{\"format\": 1, \"units\": {\"a\": {\"idleOrder\": \"dance\"}}}", "dance");
        this.assertBroken(directory.resolve("tag"), "{\"format\": 1, \"units\": {\"a\": {\"tags\": [\"giant\"]}}}", "giant");
        this.assertBroken(directory.resolve("layer"), "{\"format\": 1, \"weapons\": {\"a\": {\"targets\": {\"layers\": [\"lava\"]}}}}", "lava");
        this.assertBroken(directory.resolve("value"), "{\"format\": 1, \"units\": {\"a\": {\"hitPoints\": \"many\"}}}", "units.a.hitPoints");
        this.assertBroken(directory.resolve("condition"),
                          "{\"format\": 1, \"units\": {\"a\": {}}, \"requirements\": {\"a\": [{\"actor\": \"a\", \"completed\": \"a\"}]}}",
                          "requirements.a[0]");
        this.assertBroken(directory.resolve("namespace"), "{\"format\": 1, \"units\": {\"other:a\": {}}}", "other:a");
        this.assertBroken(directory.resolve("format"), "{\"format\": 2, \"races\": {}}", "format 2");
    }

    @Test
    void read_should_fail_for_a_pack_without_content_file_or_valid_namespace(@TempDir @NotNull Path directory) throws IOException {
        Files.writeString(directory.resolve("content.json"), "{\"format\": 1}");

        for (String manifest : List.of("{\"format\": 1, \"namespace\": \"test\"}", "{\"format\": 1, \"content\": \"content.json\"}",
                                       "{\"format\": 1, \"namespace\": \"Test\", \"content\": \"content.json\"}")) {
            Files.writeString(directory.resolve(PackManifest.FILE_NAME), manifest);

            try (PackAssets pack = PackAssets.open(LocalFolder.of(directory))) {
                Assertions.assertThrows(IOException.class, () -> PackContentReader.read(pack, new ContentRegistry()), manifest);
            }
        }

        Assertions.assertThrows(IOException.class, () -> PackAssets.openResources(PackContentReaderTest.class.getClassLoader(), "packs/missing"));
    }

    private void assertBroken(@NotNull Path directory, @NotNull String contents, @NotNull String expected) throws IOException {
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(PackManifest.FILE_NAME), CONTENT_MANIFEST);
        Files.writeString(directory.resolve("content.json"), contents);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(directory))) {
            IOException exception = Assertions.assertThrows(IOException.class, () -> PackContentReader.read(pack, new ContentRegistry()));

            Assertions.assertTrue(exception.getMessage().contains(expected), exception.getMessage());
        }
    }
}

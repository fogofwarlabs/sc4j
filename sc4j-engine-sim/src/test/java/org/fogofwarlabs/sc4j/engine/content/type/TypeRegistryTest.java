package org.fogofwarlabs.sc4j.engine.content.type;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the registration-order indices a {@link TypeRegistry} owns, its lookups, its freeze and a frozen registry of a fixed list.
 */
final class TypeRegistryTest {
    private static final int MANY_TYPES = 1000;

    @Test
    void register_should_assign_indices_in_registration_order() {
        TypeRegistry<UnitType> registry = new TypeRegistry<>("unit type");
        UnitType first = registry.register(new UnitType(ContentId.of("test", "first")));
        UnitType second = registry.register(new UnitType(ContentId.of("test", "second")));

        Assertions.assertEquals(0, registry.indexOf(first));
        Assertions.assertEquals(1, registry.indexOf(second));
        Assertions.assertSame(second, registry.get(1));
        Assertions.assertSame(second, registry.get(ContentId.of("test", "second")));
        Assertions.assertNull(registry.find(ContentId.of("test", "third")));
        Assertions.assertEquals(2, registry.getCount());
        Assertions.assertTrue(registry.contains(first));
    }

    @Test
    void register_should_reject_a_duplicate_identity_or_id_and_a_frozen_registry() {
        TypeRegistry<UnitType> registry = new TypeRegistry<>("unit type");
        UnitType type = registry.register(new UnitType(ContentId.of("test", "type")));

        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.register(type));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.register(new UnitType(ContentId.of("test", "type"))));

        registry.freeze();

        Assertions.assertThrows(IllegalStateException.class, () -> registry.register(new UnitType(ContentId.of("test", "late"))));
        Assertions.assertTrue(registry.isFrozen());
    }

    @Test
    void of_should_create_a_frozen_registry_in_list_order() {
        VisualType first = new VisualType(ContentId.of("test", "first"));
        VisualType second = new VisualType(ContentId.of("test", "second"));
        TypeRegistry<VisualType> registry = TypeRegistry.of("visual type", List.of(first, second));

        Assertions.assertTrue(registry.isFrozen());
        Assertions.assertEquals("visual type", registry.getKindName());
        Assertions.assertEquals(List.of(first, second), registry.getTypes());
        Assertions.assertEquals(1, registry.indexOf(second));
        Assertions.assertThrows(IllegalStateException.class, () -> registry.register(new VisualType(ContentId.of("test", "late"))));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TypeRegistry.of("visual type", List.of(first, first)));
    }

    @Test
    void one_identity_has_the_index_of_each_registry_it_is_registered_in() {
        UnitType first = new UnitType(ContentId.of("test", "first"));
        UnitType second = new UnitType(ContentId.of("test", "second"));
        TypeRegistry<UnitType> registry = new TypeRegistry<>("unit type");
        TypeRegistry<UnitType> reordered = new TypeRegistry<>("unit type");

        registry.register(first);
        registry.register(second);
        reordered.register(second);
        reordered.register(first);

        Assertions.assertEquals(1, registry.indexOf(second));
        Assertions.assertEquals(0, reordered.indexOf(second));
        Assertions.assertEquals(1, reordered.indexOf(first));
        Assertions.assertEquals(TypeRegistry.NO_INDEX, new TypeRegistry<UnitType>("unit type").indexOf(first));
    }

    @Test
    void index_of_should_find_every_identity_of_a_large_registry() {
        TypeRegistry<UnitType> registry = new TypeRegistry<>("unit type");
        List<UnitType> types = new ArrayList<>();

        for (int index = 0; index < MANY_TYPES; index++) {
            types.add(registry.register(new UnitType(ContentId.of("test", "type-" + index))));
        }

        for (int index = 0; index < MANY_TYPES; index++) {
            Assertions.assertEquals(index, registry.indexOf(types.get(index)));
        }
    }

    @Test
    void require_index_should_map_null_to_no_index_and_reject_foreign_types() {
        TypeRegistry<WeaponType> registry = new TypeRegistry<>("weapon type");
        WeaponType registered = registry.register(new WeaponType(ContentId.of("test", "registered")));

        Assertions.assertEquals(TypeRegistry.NO_INDEX, registry.requireIndex(null));
        Assertions.assertEquals(0, registry.requireIndex(registered));
        Assertions.assertNull(registry.resolve(TypeRegistry.NO_INDEX));
        Assertions.assertSame(registered, registry.resolve(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registry.requireIndex(new WeaponType(ContentId.of("test", "foreign"))));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> registry.get(1));
    }

    @Test
    void content_id_should_parse_and_validate_namespace_and_name() {
        ContentId id = ContentId.parse("example:units/worker");

        Assertions.assertEquals("example", id.getNamespace());
        Assertions.assertEquals("units/worker", id.getName());
        Assertions.assertEquals("example:units/worker", id.toString());
        Assertions.assertEquals(id, ContentId.of("example", "units/worker"));
        Assertions.assertEquals(id.hashCode(), ContentId.parse("example:units/worker").hashCode());
        Assertions.assertEquals(ContentId.of("pack", "worker"), ContentId.parse("worker", "pack"));
        Assertions.assertEquals(id, ContentId.parse("example:units/worker", "pack"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ContentId.parse("worker"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ContentId.parse("Example:worker"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ContentId.parse("example:"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ContentId.of("ex/ample", "worker"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ContentId.of("example", "gold mine"));
    }
}

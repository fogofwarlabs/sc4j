package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that role sets compare by role instances in any order, keep the given order and refuse a role given twice, and that roles need a name.
 */
final class RoleSetTest {
    private static final @NotNull LayerRole GLOW = new LayerRole("glow", RoleKind.COLOR);

    @Test
    void role_sets_of_the_same_instances_are_equal_in_any_order() {
        RoleSet first = RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK);
        RoleSet second = RoleSet.of(LayerRoles.TEAM_MASK, LayerRoles.COLOR);

        Assertions.assertEquals(first, second);
        Assertions.assertEquals(first.hashCode(), second.hashCode());
        Assertions.assertEquals(List.of(LayerRoles.TEAM_MASK, LayerRoles.COLOR), List.copyOf(second.getRoles()));
        Assertions.assertTrue(first.contains(LayerRoles.TEAM_MASK));
        Assertions.assertFalse(first.contains(LayerRoles.SHADOW));
        Assertions.assertNotEquals(first, RoleSet.of(LayerRoles.COLOR));
        Assertions.assertEquals(RoleSet.of(), RoleSet.of());
    }

    @Test
    void roles_of_the_same_name_are_different_roles() {
        LayerRole otherColor = new LayerRole("color", RoleKind.COLOR);

        Assertions.assertNotEquals(RoleSet.of(LayerRoles.COLOR), RoleSet.of(otherColor));
        Assertions.assertFalse(RoleSet.of(GLOW, LayerRoles.COLOR).contains(otherColor));
        Assertions.assertEquals("color", otherColor.getName());
        Assertions.assertEquals(RoleKind.SCALAR, LayerRoles.SHADOW.getKind());
    }

    @Test
    void of_should_refuse_a_role_given_twice_and_roles_need_a_name() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> RoleSet.of(GLOW, LayerRoles.COLOR, GLOW));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new LayerRole(" ", RoleKind.DATA));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> RoleSet.of(GLOW).getRoles().add(LayerRoles.COLOR));
    }
}

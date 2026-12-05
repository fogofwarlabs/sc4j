package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the content operand of an order target: the factories carry it, a lookup by kind finds only an operand of that kind, aiming a mutable
 * target drops it and copying a target keeps it.
 */
final class OrderTargetTest {
    private static final int SITE_X = 40;
    private static final int SITE_Y = 72;

    @Test
    void a_target_carries_its_operand_and_finds_it_by_kind() {
        UnitType farm = new UnitType(ContentId.of("test", "farm"));
        OrderTarget site = OrderTarget.of(SITE_X, SITE_Y, null, farm);
        OrderTarget morph = OrderTarget.ofOperand(farm);

        Assertions.assertSame(farm, site.getOperand());
        Assertions.assertSame(farm, site.findOperand(UnitType.KIND));
        Assertions.assertNull(site.findOperand(TechType.KIND));
        Assertions.assertEquals(SITE_X, site.getX());
        Assertions.assertTrue(morph.isNone());
        Assertions.assertSame(farm, morph.getOperand());
        Assertions.assertNull(OrderTarget.ofPoint(SITE_X, SITE_Y).getOperand());
    }

    @Test
    void aiming_a_mutable_target_drops_the_operand_and_copying_keeps_it() {
        UnitType farm = new UnitType(ContentId.of("test", "farm"));
        MutableOrderTarget target = new MutableOrderTarget().setPoint(SITE_X, SITE_Y).setOperand(farm);

        Assertions.assertSame(farm, target.getOperand());
        Assertions.assertSame(farm, new MutableOrderTarget().set(target).getOperand());

        target.setPoint(0, 0);

        Assertions.assertNull(target.getOperand());
    }
}

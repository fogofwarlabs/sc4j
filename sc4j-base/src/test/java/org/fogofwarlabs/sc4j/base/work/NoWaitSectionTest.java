package org.fogofwarlabs.sc4j.base.work;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests where a no-wait section begins and ends.
 */
final class NoWaitSectionTest {
    @Test
    void sections_should_nest() {
        Assertions.assertFalse(NoWaitSection.isActive());

        try (var ignored = NoWaitSection.enter()) {
            try (var ignoredToo = NoWaitSection.enter()) {
                Assertions.assertTrue(NoWaitSection.isActive());
            }

            Assertions.assertTrue(NoWaitSection.isActive());
        }

        Assertions.assertFalse(NoWaitSection.isActive());
    }

    @Test
    void the_end_of_a_nested_section_should_not_end_the_outer_one() {
        NoWaitSection outer = NoWaitSection.enter();
        NoWaitSection inner = NoWaitSection.enter();

        inner.close();
        inner.close();

        Assertions.assertTrue(NoWaitSection.isActive());

        outer.close();

        Assertions.assertFalse(NoWaitSection.isActive());
    }

    @Test
    void a_section_should_reach_its_own_thread_only() throws InterruptedException {
        AtomicReference<Boolean> active = new AtomicReference<>();
        NoWaitSection section = NoWaitSection.enter();

        Thread.ofPlatform().start(() -> {
            section.close();
            active.set(NoWaitSection.isActive());
        }).join();

        Assertions.assertTrue(NoWaitSection.isActive());

        section.close();

        Assertions.assertEquals(false, active.get());
    }
}

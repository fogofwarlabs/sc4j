package org.fogofwarlabs.sc4j.engine.animation.system;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the contexts of nested updates: one context per level, created the first time the level is entered and reused afterwards, the current
 * context of the innermost level and the exit of a level.
 */
final class ContextStackTest {
    @Test
    void enter_should_create_a_context_per_level_once_and_reuse_it() {
        List<StringBuilder> created = new ArrayList<>();
        ContextStack<StringBuilder> stack = new ContextStack<>(() -> {
            StringBuilder context = new StringBuilder();

            created.add(context);

            return context;
        });

        Assertions.assertEquals(0, stack.getDepth());
        Assertions.assertNull(stack.findCurrent());

        StringBuilder outer = stack.enter();
        StringBuilder nested = stack.enter();

        Assertions.assertNotSame(outer, nested);
        Assertions.assertSame(nested, stack.findCurrent());
        Assertions.assertEquals(2, stack.getDepth());

        stack.exit();

        Assertions.assertSame(outer, stack.findCurrent());
        Assertions.assertSame(nested, stack.enter(), "a level entered again takes its context again");

        stack.exit();
        stack.exit();

        Assertions.assertSame(outer, stack.enter());
        Assertions.assertEquals(List.of(outer, nested), created);
    }

    @Test
    void exit_should_fail_when_no_level_is_entered() {
        ContextStack<StringBuilder> stack = new ContextStack<>(StringBuilder::new);

        Assertions.assertThrows(IllegalStateException.class, stack::exit);

        stack.enter();
        stack.exit();

        Assertions.assertThrows(IllegalStateException.class, stack::exit);
        Assertions.assertEquals(0, stack.getDepth());
    }
}

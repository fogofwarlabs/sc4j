package org.fogofwarlabs.sc4j.engine.script;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the names, the signatures and the preludes of a script API definition.
 */
final class ScriptApiDefinitionTest {
    @Test
    void function_signatures_have_the_order_of_the_definitions() {
        ScriptApiDefinition definition = new ScriptApiDefinition();
        ScriptNamespace game = definition.createNamespace("game");
        ScriptNamespace unit = game.createNamespace("unit");

        unit.defineFunction("remove", 1, call -> null).defineFunction("getIds", 0, call -> null);
        definition.createHostNamespace("runtime").defineFunction("start", 2, call -> null);
        game.defineFunction("getTick", 0, call -> 0);

        Assertions.assertEquals("unit", unit.getName());
        Assertions.assertEquals("game.unit", unit.getPath());
        Assertions.assertEquals(List.of("game.unit.remove/1", "game.unit.getIds/0", "runtime.start/2", "game.getTick/0"),
                                definition.getFunctionSignatures());
    }

    @Test
    void preludes_have_the_order_of_the_additions() {
        ScriptApiDefinition definition = new ScriptApiDefinition().addPrelude("second.js", "2;").addPrelude("first.js", "1;");

        Assertions.assertEquals(List.of("second.js", "first.js"), List.copyOf(definition.getPreludes().keySet()));
        Assertions.assertEquals("1;", definition.getPreludes().get("first.js"));
        Assertions.assertTrue(definition.isHostFile("first.js"));
        Assertions.assertFalse(definition.isHostFile("third.js"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.addPrelude("first.js", "3;"));
        Assertions.assertThrows(IllegalStateException.class, () -> definition.addPrelude("third.js", ScriptApiDefinitionTest.class, "missing.js"));
    }

    @Test
    void a_name_that_is_in_use_or_no_identifier_is_rejected() {
        ScriptApiDefinition definition = new ScriptApiDefinition();
        ScriptNamespace game = definition.createNamespace("game").defineFunction("getTick", 0, call -> 0);

        game.createNamespace("unit");

        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.createHostNamespace("game"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.createNamespace("host"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> game.createNamespace("getTick"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> game.defineFunction("unit", 0, call -> null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> game.defineFunction("getUnits", -1, call -> null));

        for (String name : List.of("", "a.b", "1st", "a b", "a-b")) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> definition.createNamespace(name), name);
            Assertions.assertThrows(IllegalArgumentException.class, () -> game.defineFunction(name, 0, call -> null), name);
        }
    }

    @Test
    void has_namespace_should_return_whether_the_definition_created_it() {
        ScriptApiDefinition definition = new ScriptApiDefinition();
        ScriptNamespace unit = definition.createNamespace("game").createNamespace("unit");

        Assertions.assertTrue(definition.hasNamespace(unit));
        Assertions.assertFalse(new ScriptApiDefinition().hasNamespace(unit));
    }
}

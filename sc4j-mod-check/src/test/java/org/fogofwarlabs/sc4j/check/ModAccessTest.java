package org.fogofwarlabs.sc4j.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Tests what mods may name: the packages no mod jar may add to, the JDK list and the nearest mark of an engine element.
 */
final class ModAccessTest {
    private static final @NotNull String MARKED_PACKAGE = "org/fogofwarlabs/sc4j/base/work/";

    private static @Nullable String findRefusal(@NotNull ClassTable table, @NotNull String className) {
        ClassSummary type = table.find(className);

        Assertions.assertNotNull(type, className);

        return ModAccess.read().findRefusal(type, table);
    }

    @Test
    void is_reserved_should_hold_for_the_jdk_and_the_visible_engine() {
        ModAccess access = ModAccess.read();

        Assertions.assertTrue(access.isReserved("java/util"));
        Assertions.assertTrue(access.isReserved("java/not/there"));
        Assertions.assertTrue(access.isReserved("javax/swing"));
        Assertions.assertTrue(access.isReserved("sun/misc"));
        Assertions.assertTrue(access.isReserved("org/fogofwarlabs/sc4j/base/file"));
        Assertions.assertTrue(access.isReserved("org/fogofwarlabs/sc4j/engine/mod"));
        Assertions.assertTrue(access.isReserved("org/jetbrains/annotations"));

        Assertions.assertFalse(access.isReserved("org/fogofwarlabs/sc4j/install"), "a closed module");
        Assertions.assertFalse(access.isReserved("org/fogofwarlabs/sc4j/engine/mod/host"), "a closed package");
        Assertions.assertFalse(access.isReserved("org/lwjgl"), "a library of the engine");
        Assertions.assertFalse(access.isReserved("org/example"));
        Assertions.assertFalse(access.isReserved(""));
    }

    @Test
    void find_refusal_should_close_what_mods_do_not_see() {
        ClassTable table = new ClassTable(ModAccessTest.class.getClassLoader());

        Assertions.assertNull(findRefusal(table, "java/util/List"));
        Assertions.assertNull(findRefusal(table, "java/net/URI"));
        Assertions.assertEquals("Use NetworkAccess.", findRefusal(table, "java/net/Socket"));
        Assertions.assertNull(findRefusal(table, "org/fogofwarlabs/sc4j/base/file/LocalFile"));
        Assertions.assertNotNull(findRefusal(table, "org/fogofwarlabs/sc4j/install/InstallLayout"));
        Assertions.assertNotNull(findRefusal(table, "org/junit/jupiter/api/Test"));
        Assertions.assertEquals("The engine reads the jars of mods.", findRefusal(table, "org/fogofwarlabs/sc4j/manifest/ModJar"));
    }

    @Test
    void find_mark_should_take_the_nearest_of_member_class_and_package(@TempDir @NotNull Path directory) throws IOException {
        try (ModCheckScenario scenario = new ModCheckScenario(directory)) {
            scenario.addEngine(Map.of(
                    "org.fogofwarlabs.sc4j.base.work.marked.package-info", """
                                                                           @org.fogofwarlabs.sc4j.base.permission.ClosedToMods("The package.")
                                                                           package org.fogofwarlabs.sc4j.base.work.marked;
                                                                           """,
                    "org.fogofwarlabs.sc4j.base.work.marked.Plain", "package org.fogofwarlabs.sc4j.base.work.marked; public class Plain { }",
                    "org.fogofwarlabs.sc4j.base.work.Marked", """
                                                              package org.fogofwarlabs.sc4j.base.work;
                                                              
                                                              import org.fogofwarlabs.sc4j.base.permission.*;
                                                              
                                                              @ClosedToMods("The class.")
                                                              public class Marked {
                                                                  public static class Plain { }
                                                                  @ClosedToMods("The nested class.") public static class Closed { }
                                                                  @OpenToMods("Asks.") public static class Open { }
                                                              }
                                                              """
            ));

            ClassTable table = scenario.createTable();
            ModAccess access = ModAccess.read();
            ClassSummary inPackage = table.find("org/fogofwarlabs/sc4j/base/work/marked/Plain");
            ClassSummary open = table.find(MARKED_PACKAGE + "Marked$Open");

            Assertions.assertNotNull(inPackage);
            Assertions.assertNotNull(open);

            AccessMark packageMark = access.findMark(inPackage, table);
            AccessMark openMark = access.findMark(open, table);

            Assertions.assertNotNull(packageMark);
            Assertions.assertEquals("The package.", packageMark.getReason());
            Assertions.assertFalse(packageMark.isOpen());
            Assertions.assertNotNull(openMark);
            Assertions.assertTrue(openMark.isOpen());

            Assertions.assertEquals("The class.", findRefusal(table, MARKED_PACKAGE + "Marked"));
            Assertions.assertEquals("The class.", findRefusal(table, MARKED_PACKAGE + "Marked$Plain"));
            Assertions.assertEquals("The nested class.", findRefusal(table, MARKED_PACKAGE + "Marked$Closed"));
            Assertions.assertNull(findRefusal(table, MARKED_PACKAGE + "Marked$Open"));
        }
    }
}

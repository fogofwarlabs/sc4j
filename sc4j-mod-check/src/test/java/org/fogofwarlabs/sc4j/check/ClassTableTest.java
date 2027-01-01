package org.fogofwarlabs.sc4j.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests finding classes and members from class files as the Java virtual machine resolves them.
 */
final class ClassTableTest {
    /**
     * A class without members of its own, which extends {@code Members.Top} and implements {@code Members.Abstract}.
     */
    private static final @NotNull String MIXED_CLASS = "members/Mixed";
    private static final @NotNull String MEMBERS_SOURCE = """
                                                          package members;
                                                          
                                                          public class Members {
                                                              public interface Abstract {
                                                                  String FIELD = String.valueOf("interface");
                                                          
                                                                  void run();
                                                              }
                                                          
                                                              public interface Default {
                                                                  String LIMIT = String.valueOf("limit");
                                                          
                                                                  static void help() {
                                                                  }
                                                          
                                                                  default void run() {
                                                                  }
                                                              }
                                                          
                                                              public static class Bottom implements Default {
                                                              }
                                                          
                                                              public static class Top extends Bottom {
                                                                  public static final String FIELD = String.valueOf("top");
                                                                  public static final String LIMIT = String.valueOf("top");
                                                              }
                                                          
                                                              protected static class Nested {
                                                                  private int number;
                                                          
                                                                  protected void work(int[] numbers, java.util.Map.Entry<String, int[]> entry) {
                                                                  }
                                                              }
                                                          
                                                              private static class Hidden {
                                                              }
                                                          }
                                                          """;

    private static @Nullable String findOwner(@NotNull ClassTable table, @NotNull String owner, @NotNull String name, @NotNull String descriptor) {
        ClassTable.Resolved resolved = table.resolve(owner, name, descriptor);

        return resolved == null ? null : resolved.getOwner().getName();
    }

    private static @NotNull ClassSummary requireClass(@NotNull ClassTable table, @NotNull String name) {
        ClassSummary type = table.find(name);

        Assertions.assertNotNull(type, name);

        return type;
    }

    @Test
    void find_should_tell_where_a_class_comes_from(@TempDir @NotNull Path directory) throws IOException {
        try (ModCheckScenario scenario = new ModCheckScenario(directory)) {
            ClassTable engine = scenario.createTable();
            ClassSummary modClass = ClassSummary.read(scenario.compile(Map.of("org.example.Unit", "package org.example; class Unit { }"))
                                                              .get("org/example/Unit.class"), ClassSummary.Origin.MOD);
            ClassTable mod = engine.withMod(Map.of(modClass.getName(), modClass));

            Assertions.assertEquals(ClassSummary.Origin.JDK, requireClass(mod, "java/util/Map$Entry").getOrigin());
            Assertions.assertEquals(ClassSummary.Origin.ENGINE, requireClass(mod, "org/fogofwarlabs/sc4j/base/exception/Exceptions").getOrigin());
            Assertions.assertSame(modClass, mod.find("org/example/Unit"));
            Assertions.assertNull(engine.find("org/example/Unit"));
        }
    }

    @Test
    void resolve_should_follow_superclasses_and_interfaces() {
        ClassTable table = new ClassTable(ClassTableTest.class.getClassLoader());

        Assertions.assertEquals("java/util/Properties", findOwner(table, "java/util/Properties", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;"));
        Assertions.assertEquals("java/util/AbstractCollection", findOwner(table, "java/util/TreeSet", "toArray", "()[Ljava/lang/Object;"));
        Assertions.assertEquals("java/util/Collection", findOwner(table, "java/util/ArrayList", "parallelStream", "()Ljava/util/stream/Stream;"));
        Assertions.assertEquals("java/lang/Object", findOwner(table, "java/util/List", "toString", "()Ljava/lang/String;"));
        Assertions.assertEquals("java/lang/invoke/VarHandle", findOwner(table, "java/lang/invoke/VarHandle", "get", "([BI)I"));
        Assertions.assertNull(findOwner(table, "java/util/ArrayList", "of", "()Ljava/util/List;"), "a static method of an interface is not inherited");
        Assertions.assertNull(findOwner(table, "java/util/ArrayList", "missing", "()V"));
        Assertions.assertNull(findOwner(table, "org/example/Missing", "toString", "()Ljava/lang/String;"));
    }

    @Test
    void resolve_should_prefer_what_the_virtual_machine_takes(@TempDir @NotNull Path directory) throws IOException {
        try (ModCheckScenario scenario = new ModCheckScenario(directory)) {
            Map<String, byte[]> classFiles = scenario.compile(Map.of("members.Members", MEMBERS_SOURCE));
            Map<String, ClassSummary> classes = new HashMap<>();

            classFiles.put("members/Mixed.class", ClassFile.of().build(ClassDesc.ofInternalName(MIXED_CLASS), builder -> {
                builder.withSuperclass(ClassDesc.of("members.Members$Top"));
                builder.withInterfaceSymbols(ClassDesc.of("members.Members$Abstract"));
            }));

            for (byte[] contents : classFiles.values()) {
                ClassSummary type = ClassSummary.read(contents, ClassSummary.Origin.MOD);

                classes.put(type.getName(), type);
            }

            ClassTable table = scenario.createTable().withMod(classes);

            Assertions.assertEquals("members/Members$Default", findOwner(table, MIXED_CLASS, "run", "()V"), "a method with code comes before one without");
            Assertions.assertEquals("members/Members$Abstract", findOwner(table, "members/Members$Abstract", "run", "()V"));
            Assertions.assertNull(findOwner(table, MIXED_CLASS, "help", "()V"), "a static method of an interface is not inherited");
            Assertions.assertEquals("members/Members$Abstract", findOwner(table, MIXED_CLASS, "FIELD", "Ljava/lang/String;"),
                                    "the fields of the own interfaces come before those of the superclass");
            Assertions.assertEquals("members/Members$Top", findOwner(table, MIXED_CLASS, "LIMIT", "Ljava/lang/String;"),
                                    "the fields of the superclass come before those of its interfaces");
            Assertions.assertEquals(List.of("members/Members$Top", "members/Members$Abstract", "members/Members$Bottom", "java/lang/Object",
                                            "members/Members$Default"),
                                    table.findSupertypes(MIXED_CLASS).stream().map(ClassSummary::getName).toList());
        }
    }

    @Test
    void read_should_take_access_and_descriptions_from_the_class_file(@TempDir @NotNull Path directory) throws IOException {
        try (ModCheckScenario scenario = new ModCheckScenario(directory)) {
            Map<String, byte[]> classes = scenario.compile(Map.of("members.Members", MEMBERS_SOURCE));
            ClassSummary nested = ClassSummary.read(classes.get("members/Members$Nested.class"), ClassSummary.Origin.MOD);
            ClassSummary hidden = ClassSummary.read(classes.get("members/Members$Hidden.class"), ClassSummary.Origin.MOD);
            MemberSummary work = nested.getMembers().get("work([ILjava/util/Map$Entry;)V");
            MemberSummary number = nested.getMembers().get("numberI");

            Assertions.assertTrue(nested.isVisible(), "a protected class");
            Assertions.assertFalse(hidden.isVisible(), "a private class");
            Assertions.assertEquals("members", nested.getPackageName());
            Assertions.assertEquals(List.of("members/Members"), nested.getOuterNames());

            Assertions.assertEquals("work(int[], Map$Entry)", work.describe());
            Assertions.assertTrue(work.isMethod() && work.isVisible() && work.isOverridable() && !work.isAbstract());
            Assertions.assertEquals("([ILjava/util/Map$Entry<Ljava/lang/String;[I>;)V", work.findSignature());
            Assertions.assertEquals("number", number.describe());
            Assertions.assertFalse(number.isMethod() || number.isVisible() || number.isOverridable());
            Assertions.assertNull(number.findSignature());
        }
    }

    @Test
    void read_should_refuse_other_contents() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClassSummary.read(new byte[0], ClassSummary.Origin.MOD));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClassSummary.read(new byte[64], ClassSummary.Origin.MOD));
        Assertions.assertThrows(IllegalArgumentException.class, () -> MemberSummary.findTypes("(Ljava/lang/String)V"));
    }
}

package org.fogofwarlabs.sc4j.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the lines of the JDK access list and that the list names only what the JDK has.
 */
final class JdkAccessListTest {
    private static final @NotNull ClassTable TABLE = new ClassTable(JdkAccessListTest.class.getClassLoader());

    private static @NotNull ClassSummary requireClass(@NotNull String name) {
        ClassSummary type = TABLE.find(name.replace('.', '/'));

        Assertions.assertNotNull(type, name);

        return type;
    }

    private static @Nullable String findRefusal(@NotNull JdkAccessList list, @NotNull String className) {
        return list.findRefusal(requireClass(className));
    }

    private static @Nullable String findRefusal(@NotNull JdkAccessList list, @NotNull String className, @NotNull String memberKey) {
        ClassSummary type = requireClass(className);
        MemberSummary member = type.getMembers().get(memberKey);

        Assertions.assertNotNull(member, memberKey);

        return list.findRefusal(type, member);
    }

    private static boolean hasMember(@NotNull ClassSummary type, @NotNull String name) {
        for (MemberSummary member : type.getMembers().values()) {
            if (member.getName().equals(name) || member.describe().replace(" ", "").equals(name)) {
                return true;
            }
        }

        return false;
    }

    @Test
    void find_refusal_should_open_packages_and_single_types() {
        JdkAccessList list = new JdkAccessList(List.of("# a comment", "", "package java.util", "package java.net: URI IDN", "refuse java.util.Map -> No maps.",
                                                       "instead java.net -> Use the network of the engine."));

        Assertions.assertNull(findRefusal(list, "java.util.List"));
        Assertions.assertEquals("No maps.", findRefusal(list, "java.util.Map"));
        Assertions.assertEquals("No maps.", findRefusal(list, "java.util.Map$Entry"));
        Assertions.assertNull(findRefusal(list, "java.net.URI"));
        Assertions.assertNull(findRefusal(list, "java.net.URI$Parser"));
        Assertions.assertEquals("Use the network of the engine.", findRefusal(list, "java.net.Socket"));
        Assertions.assertNotNull(findRefusal(list, "java.util.zip.ZipFile"), "a package without a line");
    }

    @Test
    void find_refusal_should_refuse_members_by_name_and_by_parameters() {
        JdkAccessList list = new JdkAccessList(List.of("package java.lang", "refuse java.lang.System: load getenv(String) -> No.",
                                                       "only java.lang.ClassLoader: getName", "only java.lang.Runtime:"));

        Assertions.assertEquals("No.", findRefusal(list, "java.lang.System", "load(Ljava/lang/String;)V"));
        Assertions.assertEquals("No.", findRefusal(list, "java.lang.System", "getenv(Ljava/lang/String;)Ljava/lang/String;"));
        Assertions.assertNull(findRefusal(list, "java.lang.System", "getenv()Ljava/util/Map;"));
        Assertions.assertNull(findRefusal(list, "java.lang.ClassLoader", "getName()Ljava/lang/String;"));
        Assertions.assertNotNull(findRefusal(list, "java.lang.ClassLoader", "getParent()Ljava/lang/ClassLoader;"));
        Assertions.assertNotNull(findRefusal(list, "java.lang.Runtime", "exit(I)V"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"open java.util", "package", "package java.net:", "package java.net URI", "refuse java.lang.System:", "only java.lang.System"})
    void constructor_should_refuse_a_malformed_line(@NotNull String line) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new JdkAccessList(List.of(line)));
    }

    @Test
    void jdk_access_names_only_types_and_members_that_exist() throws IOException {
        List<String> missing = new ArrayList<>();

        try (InputStream input = JdkAccessList.class.getResourceAsStream("jdk-access.txt")) {
            Assertions.assertNotNull(input);

            for (String line : new String(input.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                String[] parts = line.split(" -> ")[0].split(":? ");

                if (parts[0].equals("package")) {
                    for (int index = 2; index < parts.length; index++) {
                        if (TABLE.find((parts[1] + "." + parts[index]).replace('.', '/')) == null) {
                            missing.add(parts[1] + "." + parts[index]);
                        }
                    }
                } else if (parts[0].equals("refuse") || parts[0].equals("only")) {
                    ClassSummary type = requireClass(parts[1].replaceAll(":$", ""));

                    for (int index = 2; index < parts.length; index++) {
                        if (!hasMember(type, parts[index])) {
                            missing.add(type.getName() + "." + parts[index]);
                        }
                    }
                }
            }
        }

        Assertions.assertEquals(List.of(), missing);
    }
}

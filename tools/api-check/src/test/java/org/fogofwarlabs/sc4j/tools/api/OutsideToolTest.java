package org.fogofwarlabs.sc4j.tools.api;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.test.TestSourceUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the check of what an engine leaves open to mods over small engine modules: members that reach outside, hidden types and casts.
 */
final class OutsideToolTest {
    private static final @NotNull String OPEN_PACKAGE = "org.fogofwarlabs.sc4j.engine.client.host";
    private static final @NotNull String CLOSED_PACKAGE = "org.fogofwarlabs.sc4j.runtime.host";
    private static final @NotNull String LIBRARY_CLASS = "org.example.library.Native";

    private static final @NotNull String IMPORTS = """
                                                   import java.io.File;
                                                   import java.nio.file.Path;
                                                   import java.util.List;
                                                   import java.util.Map;
                                                   import java.util.function.Supplier;
                                                   import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
                                                   import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
                                                   
                                                   """;

    private static @NotNull Path getLocation(@NotNull Class<?> type) {
        try {
            return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException exception) {
            return Assertions.fail(exception);
        }
    }

    private static @NotNull String readText(@NotNull ByteArrayOutputStream stream) {
        return stream.toString(StandardCharsets.UTF_8);
    }


    private @NotNull Path directory;
    private @NotNull Path module;
    private @NotNull Path library;
    private @NotNull ByteArrayOutputStream output;
    private @NotNull ByteArrayOutputStream errors;

    private int run(@NotNull String @NotNull ... arguments) {
        return OutsideTool.run(arguments, new PrintStream(this.output, true, StandardCharsets.UTF_8),
                               new PrintStream(this.errors, true, StandardCharsets.UTF_8));
    }

    /**
     * Compiles an engine module and checks it.
     *
     * @param sources the body of each class below its package and imports, by qualified class name
     * @return the problems, without the packages of the module
     */
    private @NotNull List<@NotNull String> findProblems(@NotNull Map<@NotNull String, @NotNull String> sources) throws IOException {
        Map<String, String> complete = new LinkedHashMap<>();

        for (Map.Entry<String, String> source : sources.entrySet()) {
            String packageName = source.getKey().substring(0, source.getKey().lastIndexOf('.'));

            complete.put(source.getKey(), "package " + packageName + ";\n\n" + IMPORTS + source.getValue());
        }

        TestJarUtils.write(this.module, TestSourceUtils.compile(this.directory.resolve("module"), complete, this.library,
                                                                getLocation(OpenToMods.class)));

        int exitCode = this.run(this.module.toString(), "--", this.library.toString(), getLocation(NotNull.class).toString());
        List<String> lines = readText(this.errors).lines().map(line -> line.replace(OPEN_PACKAGE + ".", "").replace(CLOSED_PACKAGE + ".", "")).toList();

        Assertions.assertEquals(lines.isEmpty() ? 0 : 1, exitCode, lines.toString());

        return lines.isEmpty() ? lines : lines.subList(0, lines.size() - 1);
    }

    @BeforeEach
    void writeLibrary(@TempDir @NotNull Path directory) throws IOException {
        String source = "package org.example.library; public class Native { public static void call() { } }";

        this.directory = directory;
        this.module    = directory.resolve("module.jar");
        this.library   = directory.resolve("library.jar");
        this.output    = new ByteArrayOutputStream();
        this.errors    = new ByteArrayOutputStream();

        TestJarUtils.write(this.library, TestSourceUtils.compile(directory.resolve("library"), Map.of(LIBRARY_CLASS, source)));
    }

    @Test
    void run_should_name_the_members_that_reach_outside_without_a_decision() throws IOException {
        List<String> problems = this.findProblems(Map.of(
                OPEN_PACKAGE + ".Engine", """
                                          public final class Engine {
                                              private static final class Holder {
                                                  private static final boolean DELETED = new File("a").delete();
                                                  private static int count = 1;
                                              }
                                          
                                              private void remove() { new File("a").delete(); }
                                          
                                              public void delete() { new File("a").delete(); }
                                              public void deleteLater() { this.remove(); }
                                              public Runnable createDeletion() { return () -> new File("a").delete(); }
                                              public int count() { return Holder.count; }
                                              public void callLibrary() { org.example.library.Native.call(); }
                                          
                                              @OpenToMods("Deletes only what is its own.") public void deleteOwn() { this.remove(); }
                                              @ClosedToMods("Deletes everything.") public void deleteAll() { this.remove(); }
                                          
                                              public void callOwn() { this.deleteOwn(); }
                                              public void callAll() { this.deleteAll(); }
                                              public String describe(Object value) { return value.getClass().getMethods().length + Path.of("a").getFileName().toString(); }
                                              void deleteInside() { this.remove(); }
                                          }
                                          """));

        Assertions.assertEquals(List.of(
                "undecided: Engine.callAll() <- Engine.deleteAll() <- Engine.remove() <- java.io.File.<init>(String)",
                "undecided: Engine.callLibrary() <- org.example.library.Native.call()",
                "undecided: Engine.count() <- Engine$Holder.<clinit>() <- java.io.File.<init>(String)",
                "undecided: Engine.createDeletion() <- Engine.lambda$createDeletion$0() <- java.io.File.<init>(String)",
                "undecided: Engine.delete() <- java.io.File.<init>(String)",
                "undecided: Engine.deleteLater() <- Engine.remove() <- java.io.File.<init>(String)"
        ), problems);
    }

    @Test
    void run_should_follow_an_open_interface_into_closed_implementations() throws IOException {
        List<String> problems = this.findProblems(Map.of(
                OPEN_PACKAGE + ".Window", "public interface Window { String getText(); int getWidth(); }",
                OPEN_PACKAGE + ".Task", "public interface Task { void stop(); }",
                CLOSED_PACKAGE + ".NativeWindow", """
                                                  public final class NativeWindow implements org.fogofwarlabs.sc4j.engine.client.host.Window {
                                                      @Override public String getText() { org.example.library.Native.call(); return ""; }
                                                      @Override public int getWidth() { return 1; }
                                                  }
                                                  """,
                CLOSED_PACKAGE + ".Process", "public class Process { public void stop() { org.example.library.Native.call(); } }",
                CLOSED_PACKAGE + ".ProcessTask", "public class ProcessTask extends Process implements org.fogofwarlabs.sc4j.engine.client.host.Task { }"
        ));

        Assertions.assertEquals(List.of("undecided: Task.stop() <- Process.stop() <- org.example.library.Native.call()",
                                        "undecided: Window.getText() <- NativeWindow.getText() <- org.example.library.Native.call()"), problems);
    }

    @Test
    void run_should_name_the_open_members_that_hide_a_refused_type() throws IOException {
        List<String> problems = this.findProblems(Map.of(
                OPEN_PACKAGE + ".Places", """
                                          public final class Places<T> {
                                              public final List<? extends Path> all = null;
                                          
                                              public Map<String, Path[]> getNamed(int count, T value) { return null; }
                                              public <P extends Comparable<Path>> void add(P place) { }
                                              public Map<String, T> getOthers() { return null; }
                                          
                                              @ClosedToMods("Gives places.") public List<Path> getClosed() { return null; }
                                              List<Path> getInside() { return null; }
                                          }
                                          """,
                OPEN_PACKAGE + ".PathSupplier", "public final class PathSupplier implements Supplier<Object> { @Override public Path get() { return null; } }",
                OPEN_PACKAGE + ".PathOrder", "public interface PathOrder extends java.util.Comparator<Path> { }"
        ));

        Assertions.assertEquals(List.of("hidden: PathOrder has java.nio.file.Path in its generic supertypes",
                                        "hidden: PathSupplier.get() hides get()",
                                        "hidden: Places.add(Comparable) has java.nio.file.Path in its generic signature",
                                        "hidden: Places.all has java.nio.file.Path in its generic signature",
                                        "hidden: Places.getNamed(int, Object) has java.nio.file.Path in its generic signature"), problems);
    }

    @Test
    void run_should_name_the_closed_objects_that_a_cast_opens() throws IOException {
        String window = "implements View, AutoCloseable { @Override public int getWidth() { return 1; } ";
        List<String> problems = this.findProblems(Map.of(
                OPEN_PACKAGE + ".View", "public interface View { int getWidth(); }",
                OPEN_PACKAGE + ".Reader", "public interface Reader extends AutoCloseable { @Override void close(); }",
                OPEN_PACKAGE + ".Listener", "public interface Listener { void open(int index, View view); void read(Reader reader); }",
                OPEN_PACKAGE + ".OldWindow", "@ClosedToMods(\"Closes the window.\") public final class OldWindow " + window +
                                             "@Override public void close() { } }",
                OPEN_PACKAGE + ".DecidedWindow", "@ClosedToMods(\"Decided.\") public final class DecidedWindow " + window +
                                                 "@OpenToMods(\"Closes only what the mod opened.\") @Override public void close() { } }",
                OPEN_PACKAGE + ".NewWindow", """
                                             @ClosedToMods("The window.") public final class NewWindow implements View, Comparable<NewWindow> {
                                                 @Override public int getWidth() { return 1; }
                                                 @Override public int compareTo(NewWindow other) { return 0; }
                                                 public void close() { }
                                             }
                                             """,
                OPEN_PACKAGE + ".OwnReader", "@ClosedToMods(\"Whoever reads closes it.\") public final class OwnReader implements Reader { " +
                                             "@Override public void close() { } }"
        ));

        Assertions.assertEquals(List.of("cast: OldWindow is handed out as View and casts to java.lang.AutoCloseable.close()"), problems);
    }

    @Test
    void run_should_pass_an_engine_with_every_member_decided() throws IOException {
        Assertions.assertEquals(List.of(), this.findProblems(Map.of(OPEN_PACKAGE + ".Engine", """
                                                                                              public final class Engine {
                                                                                                  @OpenToMods("Its own file.") public void delete() { new File("a").delete(); }
                                                                                              }
                                                                                              """)));
        Assertions.assertTrue(readText(this.output).startsWith("1 classes: 0 undecided, 0 hidden types, 0 casts"), readText(this.output));
    }

    @Test
    void run_should_refuse_a_wrong_command_line_and_a_missing_jar() {
        Assertions.assertEquals(2, this.run());
        Assertions.assertEquals(2, this.run(this.library.toString()));
        Assertions.assertEquals(2, this.run("--", this.library.toString()));
        Assertions.assertEquals(1, this.run(this.directory.resolve("missing.jar").toString(), "--"));
        Assertions.assertEquals("", readText(this.output));
    }
}

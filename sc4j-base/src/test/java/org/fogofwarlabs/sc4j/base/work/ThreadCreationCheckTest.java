package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Checks that the thread creation check finds the threads, timers, executors, futures and HTTP clients a source creates, in the source
 * folders it is given, outside the allowed sources.
 */
final class ThreadCreationCheckTest {
    private static final @NotNull String CREATING_SOURCE = "class Sample {\n    Thread thread = new Thread(task);\n}\n";

    private static void writeSource(@NotNull Path root, @NotNull String relative) throws IOException {
        Path file = root.resolve(relative);

        Files.createDirectories(file.getParent());
        Files.writeString(file, CREATING_SOURCE, StandardCharsets.UTF_8);
    }

    @Test
    void find_thread_creations_should_check_the_matching_source_folders_outside_the_allowed_sources(@TempDir Path root) throws IOException {
        writeSource(root, "game/src/main/java/org/example/Game.java");
        writeSource(root, "game/src/test/java/org/example/GameTest.java");
        writeSource(root, "launcher/src/main/java/org/example/Launcher.java");
        writeSource(root, "mods/example/src/main/java/org/example/Example.java");

        ThreadCreationCheck check = new ThreadCreationCheck(root, List.of("*/src/main/java", "mods/*/src/main/java"), List.of("launcher/"));

        Assertions.assertEquals(List.of("game/src/main/java/org/example/Game.java:2: new Thread(",
                                        "mods/example/src/main/java/org/example/Example.java:2: new Thread("),
                                check.findThreadCreations());
    }

    @Test
    void find_thread_creations_should_fail_without_a_checked_source(@TempDir Path root) throws IOException {
        writeSource(root, "launcher/src/main/java/org/example/Launcher.java");

        ThreadCreationCheck check = new ThreadCreationCheck(root, List.of("*/src/main/java"), List.of("launcher/"));

        Assertions.assertThrows(IllegalStateException.class, check::findThreadCreations);
    }

    @Test
    void find_source_thread_creations_should_skip_shutdown_hooks_only() {
        String code = String.join("\n",
                                  "Runtime.getRuntime().addShutdownHook(new Thread(this::restore, NAME));",
                                  "Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name(NAME).unstarted(this::restore));",
                                  "start(new Thread(this::restore));",
                                  "Thread.ofPlatform().start(this::restore);");

        Assertions.assertEquals(List.of("3: new Thread(", "4: Thread.ofPlatform"), ThreadCreationCheck.findSourceThreadCreations(code));
    }

    @Test
    void find_source_thread_creations_should_find_default_executors_and_skip_given_ones() {
        String code = String.join("\n",
                                  "import java.util.Timer;",
                                  "class Sample extends Thread {",
                                  "    Object a = CompletableFuture.supplyAsync(() -> compute(1, 2));",
                                  "    Object b = CompletableFuture.runAsync(task, lane);",
                                  "    Object c = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();",
                                  "    Object d = HttpClient.newBuilder().executor(lane).build();",
                                  "    Object e = new Timer(\"name\");",
                                  "    Object f = new java.util.Timer();",
                                  "    Object g = HttpClient.newHttpClient();",
                                  "    Object h = new ThreadLocal<>();",
                                  "}");

        Assertions.assertEquals(List.of("2: extends Thread", "8: new java.util.Timer(", "9: HttpClient.newHttpClient(", "7: new Timer(",
                                        "3: CompletableFuture.supplyAsync(", "5: HttpClient.newBuilder()"),
                                ThreadCreationCheck.findSourceThreadCreations(code));
    }

    @Test
    void find_source_thread_creations_should_skip_comments() {
        String code = String.join("\n",
                                  "class Sample {",
                                  "    // Object a = new Thread(task);",
                                  "    /* Object b = Executors.newSingleThreadExecutor(); */",
                                  "    Object c = new Thread(task);",
                                  "}");

        Assertions.assertEquals(List.of("4: new Thread("), ThreadCreationCheck.findSourceThreadCreations(code));
    }

    @Test
    void find_source_thread_creations_should_skip_a_timer_of_another_type() {
        String code = String.join("\n",
                                  "class Sample {",
                                  "    Object timer = new Timer(owner, id, callback);",
                                  "    Thread.Builder builder = null;",
                                  "}");

        Assertions.assertEquals(List.of(), ThreadCreationCheck.findSourceThreadCreations(code));
    }

    @Test
    void find_source_thread_creations_should_find_imported_futures_and_timers() {
        String code = String.join("\n",
                                  "import static java.util.concurrent.CompletableFuture.supplyAsync;",
                                  "import java.util.*;",
                                  "class Sample {",
                                  "    Object a = supplyAsync(() -> compute(1, 2));",
                                  "    Object b = supplyAsync(task, lane);",
                                  "    Object c = new Timer();",
                                  "    Object d = other.supplyAsync(task);",
                                  "}");

        Assertions.assertEquals(List.of("6: new Timer(", "4: supplyAsync("), ThreadCreationCheck.findSourceThreadCreations(code));
    }

    @Test
    void find_source_thread_creations_should_skip_a_timer_imported_by_name_from_another_package() {
        String code = String.join("\n",
                                  "import java.util.*;",
                                  "import org.example.Timer;",
                                  "class Sample {",
                                  "    Object timer = new Timer(owner, id, callback);",
                                  "    Object future = supplyAsync(task);",
                                  "}");

        Assertions.assertEquals(List.of(), ThreadCreationCheck.findSourceThreadCreations(code));
    }
}

package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Checks that the main and harness sources of the engine create threads, timers, executors, parallel streams, default-executor futures and HTTP
 * clients only through the work service.
 */
final class ThreadCreationTest {
    /**
     * The system property that names the root folder of the engine's sources, set by the build.
     */
    private static final @NotNull String SOURCE_ROOT_PROPERTY = "sc4j.sourceRoot";
    /**
     * The checked source folders: the main and harness sources of the modules of the root and of the folders that group modules.
     */
    private static final @NotNull List<@NotNull String> SOURCE_FOLDERS = List.of(
            "*/src/main/java", "*/src/harness/java",
            "mods/*/src/main/java", "mods/*/src/harness/java",
            "tools/*/src/main/java", "tools/*/src/harness/java"
    );
    /**
     * The sources outside the work service's rule: the work service itself, the launcher and the Beacon.Link node, and the launcher's side of
     * the runtime link.
     */
    private static final @NotNull List<@NotNull String> ALLOWED = List.of(
            "sc4j-base/src/main/java/org/fogofwarlabs/sc4j/base/work/",
            "sc4j-launcher/",
            "sc4j-beaconlink-node/",
            "sc4j-runtime-link/src/main/java/org/fogofwarlabs/sc4j/runtime/link/LauncherLinkServer.java"
    );

    @Test
    void engine_sources_create_threads_only_through_the_work_service() throws IOException {
        ThreadCreationCheck check = new ThreadCreationCheck(Path.of(System.getProperty(SOURCE_ROOT_PROPERTY)), SOURCE_FOLDERS, ALLOWED);

        Assertions.assertEquals(List.of(), check.findThreadCreations(), "threads created outside the work service (org.fogofwarlabs.sc4j.base.work)");
    }
}

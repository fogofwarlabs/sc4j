package org.fogofwarlabs.sc4j.launcher.update;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;

/**
 * Tests the launcher's release service: it fails a request before the launcher looked, holds a request while a look runs and answers it with
 * the look's latest version, and answers no bytes after a look that could not read the release.
 */
final class LauncherReleaseServiceTest {
    private static final @NotNull SemanticVersion LATEST = SemanticVersion.parse("1.2.0");

    @Test
    void service_fails_before_a_look_and_answers_a_held_request_when_the_look_ends() throws Exception {
        LauncherReleaseService service = new LauncherReleaseService();
        CompletableFuture<byte[]> early = service.handle(ReleaseCodecUtils.encodeRequest());

        Assertions.assertTrue(early.isCompletedExceptionally(), "the launcher has not looked");

        service.startLook();

        CompletableFuture<byte[]> held = service.handle(ReleaseCodecUtils.encodeRequest());

        Assertions.assertFalse(held.isDone(), "a request waits for the look that runs");

        service.finishLook(LATEST);

        Assertions.assertEquals(LATEST, ReleaseCodecUtils.decodeLatestVersion(held.getNow(null)));
        Assertions.assertEquals(LATEST, ReleaseCodecUtils.decodeLatestVersion(service.handle(ReleaseCodecUtils.encodeRequest()).getNow(null)));
    }

    @Test
    void service_answers_no_bytes_after_a_look_that_could_not_read_the_release() {
        LauncherReleaseService service = new LauncherReleaseService();

        service.startLook();
        service.finishLook(null);

        Assertions.assertArrayEquals(new byte[0], service.handle(ReleaseCodecUtils.encodeRequest()).getNow(null));
    }
}

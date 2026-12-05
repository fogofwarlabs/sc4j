package org.fogofwarlabs.sc4j.catalog;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

/**
 * Tests the answers of the release service on the launcher link: a latest version round-trips, a look that could not read the release answers
 * no bytes, and an answer that is not a version is refused.
 */
final class ReleaseCodecUtilsTest {
    private static final @NotNull SemanticVersion LATEST = SemanticVersion.parse("1.2.0");

    @Test
    void latest_version_round_trips_and_an_empty_answer_is_an_unread_release() throws ReleaseException {
        byte[] unread = ReleaseCodecUtils.encodeLatestVersion(null);

        Assertions.assertEquals(LATEST, ReleaseCodecUtils.decodeLatestVersion(ReleaseCodecUtils.encodeLatestVersion(LATEST)));
        Assertions.assertEquals(0, ReleaseCodecUtils.encodeRequest().length);
        Assertions.assertEquals(0, unread.length);
        Assertions.assertEquals(ReleaseProblem.UNAVAILABLE,
                                Assertions.assertThrows(ReleaseException.class, () -> ReleaseCodecUtils.decodeLatestVersion(unread)).getProblem());
    }

    @Test
    void decode_latest_version_should_refuse_an_answer_that_is_not_a_version() {
        byte[] answer = "latest".getBytes(StandardCharsets.UTF_8);
        ReleaseException exception = Assertions.assertThrows(ReleaseException.class, () -> ReleaseCodecUtils.decodeLatestVersion(answer));

        Assertions.assertEquals(ReleaseProblem.INVALID_RESPONSE, exception.getProblem());
    }
}

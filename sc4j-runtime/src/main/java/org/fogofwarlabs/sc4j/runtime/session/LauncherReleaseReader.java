package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseReader;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkClient;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Reads the latest release from the launcher that started the run through the launcher's release service
 * ({@value ReleaseCodecUtils#SERVICE_NAME}). When the launcher fails the request (it has not read the release, or the link closed), the
 * fallback reader reads the release; an answer that does not come within the timeout fails the read.
 */
final class LauncherReleaseReader implements ReleaseReader {
    private static final @NotNull Duration ANSWER_TIMEOUT = Duration.ofSeconds(30);

    private final @NotNull LauncherLinkClient link;
    private final @NotNull ReleaseReader fallback;
    private final @NotNull Duration timeout;

    /**
     * Creates a {@link LauncherReleaseReader} instance that waits for the launcher's answer for 30 seconds.
     *
     * @param link     the launcher link of the run
     * @param fallback the reader of the release when the launcher fails the request
     */
    LauncherReleaseReader(@NotNull LauncherLinkClient link, @NotNull ReleaseReader fallback) {
        this(link, fallback, ANSWER_TIMEOUT);
    }

    /**
     * Creates a {@link LauncherReleaseReader} instance.
     *
     * @param link     the launcher link of the run
     * @param fallback the reader of the release when the launcher fails the request
     * @param timeout  how long the reader waits for the launcher's answer
     */
    LauncherReleaseReader(@NotNull LauncherLinkClient link, @NotNull ReleaseReader fallback, @NotNull Duration timeout) {
        this.link     = link;
        this.fallback = fallback;
        this.timeout  = timeout;
    }

    /**
     * Reads the version of the latest release. The call may block.
     * <p>
     * The version comes from the launcher's answer, or from the fallback reader when the launcher fails the request.
     *
     * @return the version of the latest release, such as {@code 0.1.4}
     * @throws IOException if the latest release cannot be read, or the wait for the answer times out or is interrupted
     */
    @Override
    public @NotNull SemanticVersion readLatestVersion() throws IOException {
        byte[] answer;

        try {
            answer = this.link.request(ReleaseCodecUtils.SERVICE_NAME, ReleaseCodecUtils.encodeRequest())
                              .get(this.timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException exception) {
            return this.fallback.readLatestVersion();
        } catch (TimeoutException exception) {
            throw new ReleaseException(ReleaseProblem.UNAVAILABLE, "The launcher did not answer with the latest release in time", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw new ReleaseException(ReleaseProblem.UNAVAILABLE, "The wait for the latest release was interrupted", exception);
        }

        return ReleaseCodecUtils.decodeLatestVersion(answer);
    }
}

package org.fogofwarlabs.sc4j.catalog;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.util.concurrent.Executor;

/**
 * Reads the version of the latest release once for a {@link ReleaseStatus}: from the releases of a repository ({@link #ofRepository},
 * {@link #ofSc4jReleases}) or from a source that already read it, such as the launcher that started a run.
 */
@FunctionalInterface
public interface ReleaseReader {
    /**
     * Creates a {@link ReleaseReader} instance that reads the latest SC4J release on GitHub ({@link ReleaseCheck#DEFAULT_REPOSITORY}).
     *
     * @param executor the executor of the HTTP client's tasks, such as a blocking {@link org.fogofwarlabs.sc4j.base.work.WorkLane}
     * @return the created {@link ReleaseReader} instance
     */
    static @NotNull ReleaseReader ofSc4jReleases(@NotNull Executor executor) {
        return ofRepository(ReleaseClient.GITHUB_API, ReleaseCheck.DEFAULT_REPOSITORY, executor);
    }

    /**
     * Creates a {@link ReleaseReader} instance that reads the latest release of a repository: the version of its tag.
     *
     * @param api        the address of the GitHub REST API ({@link ReleaseClient#GITHUB_API})
     * @param repository the repository whose latest release is read
     * @param executor   the executor of the HTTP client's tasks, such as a blocking {@link org.fogofwarlabs.sc4j.base.work.WorkLane}
     * @return the created {@link ReleaseReader} instance
     */
    static @NotNull ReleaseReader ofRepository(@NotNull URI api, @NotNull ReleaseRepository repository, @NotNull Executor executor) {
        return () -> ReleaseCheck.read(new ReleaseClient(api, executor), repository, null).getLatestVersion();
    }

    /**
     * Reads the version of the latest release. The call may block.
     *
     * @return the version of the latest release, such as {@code 0.1.4}
     * @throws ReleaseException if the latest release cannot be read
     */
    @NotNull SemanticVersion readLatestVersion() throws ReleaseException;
}

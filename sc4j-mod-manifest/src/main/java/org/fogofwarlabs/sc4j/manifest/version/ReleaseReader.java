package org.fogofwarlabs.sc4j.manifest.version;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the version of the latest release once for a {@link ReleaseStatus}, such as from the releases of a repository or from the launcher that
 * started a run.
 */
@ClosedToMods("Use ModServices.findReleaseStatus.")
@FunctionalInterface
public interface ReleaseReader {
    /**
     * Reads the version of the latest release. The call may block.
     *
     * @return the version of the latest release, such as {@code 0.1.4}
     * @throws IOException if the latest release cannot be read
     */
    @NotNull SemanticVersion readLatestVersion() throws IOException;
}

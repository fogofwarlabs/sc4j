package org.fogofwarlabs.sc4j.launcher.install;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Lists the states of an installed mod jar against the known releases of its repository.
 */
public enum ModReleaseState {
    /**
     * The jar is the release it was installed from and no newer release is known, or the install ships the jar.
     */
    LATEST,
    /**
     * The jar is the release it was installed from, and a newer release is known.
     */
    OLDER,
    /**
     * The jar was not installed from a release, such as a jar copied into {@code mods/} or built from source, or its version differs from the
     * release it was installed from.
     */
    UNRELEASED;

    /**
     * Decides the state of an installed mod jar: {@link #LATEST} for a shipped jar; {@link #UNRELEASED} without a record, or if the recorded
     * tag is a version other than the jar's; else {@link #OLDER} if a newer release is known and {@link #LATEST} otherwise.
     *
     * @param version         the version of the jar's manifest
     * @param recordedRelease the tag of the release the jar was installed from ({@link ModSource#getRelease()}), or {@code null} if the jar has no record
     * @param newerKnown      whether a newer release of the repository is known ({@link ModInstaller#findUpdates})
     * @param shipped         whether the install ships the jar, which launcher updates update
     * @return the state of the jar
     */
    public static @NotNull ModReleaseState decide(@NotNull SemanticVersion version, @Nullable String recordedRelease,
                                                  boolean newerKnown, boolean shipped) {
        if (shipped) {
            return LATEST;
        }

        if (recordedRelease == null) {
            return UNRELEASED;
        }

        SemanticVersion recorded = SemanticVersion.parseTag(recordedRelease);

        if (recorded != null && !recorded.toString().equals(version.toString())) {
            return UNRELEASED;
        }

        return newerKnown ? OLDER : LATEST;
    }
}

package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.jetbrains.annotations.NotNull;

/**
 * Describes a mod another mod builds on, an entry of the manifest's {@code requires}: the required mod's id and the lowest version of it the
 * mod is built against. The runtime loads the required mod's jar beside the mod and lets the mod use its classes.
 * <p>
 * An installed version satisfies the requirement when it has the same major version, at major version {@code 0} also the same minor version
 * (every minor version may break its API there), and is not lower than the required version.
 */
public final class ModRequirement {
    private static final int UNSTABLE_MAJOR = 0;

    private final @NotNull String id;
    private final @NotNull SemanticVersion version;

    /**
     * Creates a {@link ModRequirement} instance.
     *
     * @param id      the id of the required mod
     * @param version the lowest version of the required mod
     */
    public ModRequirement(@NotNull String id, @NotNull SemanticVersion version) {
        this.id      = id;
        this.version = version;
    }

    /**
     * @return the id of the required mod ({@code id})
     */
    public @NotNull String getId() {
        return this.id;
    }

    /**
     * @return the lowest version of the required mod ({@code version})
     */
    public @NotNull SemanticVersion getVersion() {
        return this.version;
    }

    /**
     * Checks whether an installed version of the required mod satisfies the requirement: the major versions are equal, at major version
     * {@code 0} also the minor versions, and the installed version is not lower than the required one.
     *
     * @param installed the installed version
     * @return {@code true} if the installed version satisfies the requirement, {@code false} otherwise
     */
    public boolean isSatisfiedBy(@NotNull SemanticVersion installed) {
        if (installed.getMajor() != this.version.getMajor()) {
            return false;
        }

        if (installed.getMajor() == UNSTABLE_MAJOR && installed.getMinor() != this.version.getMinor()) {
            return false;
        }

        return installed.compareTo(this.version) >= 0;
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the id and the version, separated by a space, such as {@code base-game 0.3.1}.
     */
    @Override
    public @NotNull String toString() {
        return this.id + ' ' + this.version;
    }
}

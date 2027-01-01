package org.fogofwarlabs.sc4j.launcher.install;

import org.fogofwarlabs.sc4j.launcher.catalog.ModIssue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the result of a mod install: the jar that joined {@code mods/}, or the reasons the jar was refused.
 */
public final class ModInstallResult {
    private final @Nullable String jarName;
    private final @NotNull List<@NotNull ModIssue> issues;

    /**
     * Creates a {@link ModInstallResult} instance.
     *
     * @param jarName the file name of the installed jar, or {@code null} if the jar was refused
     * @param issues  the reasons the jar was refused, empty if it was installed
     */
    public ModInstallResult(@Nullable String jarName, @NotNull List<@NotNull ModIssue> issues) {
        this.jarName = jarName;
        this.issues  = List.copyOf(issues);
    }

    /**
     * @return the file name of the installed jar in {@code mods/}, or {@code null} if the jar was refused
     */
    public @Nullable String findJarName() {
        return this.jarName;
    }

    /**
     * @return the reasons the jar was refused, empty if it was installed
     */
    public @NotNull List<@NotNull ModIssue> getIssues() {
        return this.issues;
    }
}

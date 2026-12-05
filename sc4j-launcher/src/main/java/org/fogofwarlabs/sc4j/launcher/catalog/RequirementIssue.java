package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.manifest.ModRequirement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reports that a mod requires another mod ({@link ModRequirement}) that {@code mods/} does not hold once in a version that satisfies it:
 * the required mod is not installed, is installed in more than one jar, or is installed in a version that does not satisfy the requirement.
 * The mod cannot be started until the required mod is installed once in a fitting version.
 */
public final class RequirementIssue implements ModIssue {
    private static final @NotNull String MISSING_KEY = "issue.requires.missing";
    private static final @NotNull String DUPLICATE_KEY = "issue.requires.duplicate";
    private static final @NotNull String VERSION_KEY = "issue.requires.version";

    private static final @NotNull String MISSING_DETAIL_FORMAT = "requires.missing: {0} {1} is not installed";
    private static final @NotNull String DUPLICATE_DETAIL_FORMAT = "requires.duplicate: {0} is installed more than once";
    private static final @NotNull String VERSION_DETAIL_FORMAT = "requires.version: {0} {1} is required, {2} is installed";

    /**
     * Lists why the installed mods do not satisfy a requirement.
     */
    public enum Reason {
        /**
         * No jar in {@code mods/} declares the required mod's id.
         */
        MISSING,
        /**
         * More than one jar in {@code mods/} declares the required mod's id.
         */
        DUPLICATE,
        /**
         * The one jar that declares the required mod's id has a version that does not satisfy the requirement.
         */
        VERSION
    }


    private final @NotNull ModRequirement requirement;
    private final @NotNull Reason reason;
    private final @Nullable SemanticVersion installedVersion;

    /**
     * Creates a {@link RequirementIssue} instance.
     *
     * @param requirement      the requirement that is not satisfied
     * @param reason           why it is not satisfied
     * @param installedVersion the installed version of the required mod for {@link Reason#VERSION}, or {@code null} for the other reasons
     */
    public RequirementIssue(@NotNull ModRequirement requirement, @NotNull Reason reason, @Nullable SemanticVersion installedVersion) {
        this.requirement      = requirement;
        this.reason           = reason;
        this.installedVersion = installedVersion;
    }

    /**
     * @return {@link ModStatus#ERROR}: the mod cannot be started without the required mod
     */
    @Override
    public @NotNull ModStatus getStatus() {
        return ModStatus.ERROR;
    }

    /**
     * @return the requirement that is not satisfied
     */
    public @NotNull ModRequirement getRequirement() {
        return this.requirement;
    }

    /**
     * @return why the requirement is not satisfied
     */
    public @NotNull Reason getReason() {
        return this.reason;
    }

    /**
     * @return the installed version of the required mod for {@link Reason#VERSION}, or {@code null} for the other reasons
     */
    public @Nullable SemanticVersion getInstalledVersion() {
        return this.installedVersion;
    }

    /**
     * Describes the issue for the user.
     *
     * @param texts the launcher texts of the display language
     * @return the localized reason, naming the required mod and version
     */
    @Override
    public @NotNull String describe(@NotNull LauncherTexts texts) {
        return switch (this.reason) {
            case MISSING -> texts.format(MISSING_KEY, this.requirement.getId(), this.requirement.getVersion());
            case DUPLICATE -> texts.format(DUPLICATE_KEY, this.requirement.getId());
            case VERSION -> texts.format(VERSION_KEY, this.requirement.getId(), this.requirement.getVersion(), this.installedVersion);
        };
    }

    /**
     * Describes the issue on one line in English, for the console and for copied reports.
     *
     * @return the technical description, such as {@code requires.missing: base 1.0.0 is not installed}
     */
    @Override
    public @NotNull String describeDetail() {
        return switch (this.reason) {
            case MISSING -> Exceptions.format(MISSING_DETAIL_FORMAT, this.requirement.getId(), this.requirement.getVersion());
            case DUPLICATE -> Exceptions.format(DUPLICATE_DETAIL_FORMAT, this.requirement.getId());
            case VERSION -> Exceptions.format(VERSION_DETAIL_FORMAT, this.requirement.getId(), this.requirement.getVersion(), this.installedVersion);
        };
    }
}

package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.jetbrains.annotations.NotNull;

/**
 * Describes one reason why a mod is not {@link ModStatus#READY}: a problem of its jar or manifest, code it may not use, an id shared with
 * another jar, a required mod that is missing or does not fit, or a problem of its saved settings.
 */
public sealed interface ModIssue permits ManifestIssue, CodeIssue, IdConflictIssue, RequirementIssue, SettingsIssue {
    /**
     * @return the status the issue gives the mod, {@link ModStatus#WARNING} or {@link ModStatus#ERROR}
     */
    @NotNull ModStatus getStatus();

    /**
     * Describes the issue for the user.
     *
     * @param texts the launcher texts of the display language
     * @return the localized reason
     */
    @NotNull String describe(@NotNull LauncherTexts texts);

    /**
     * Describes the issue on one line in English, for the console and for copied reports.
     *
     * @return the technical description, such as {@code field.missing (entry): The field is required.}
     */
    @NotNull String describeDetail();
}

package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names content in the user's language: unit types, resource and capacity kinds, techs, upgrades and the site refusals of a mod's own rules.
 */
@FunctionalInterface
public interface ContentNames {
    /**
     * Returns the shown name of a content type.
     *
     * @param type the content type
     * @return the name
     */
    @NotNull String getName(@NotNull ContentType type);

    /**
     * Finds the shown text of a site refusal ({@link ActionVerdict.Reason#INVALID_SITE}), such as one a mod defines
     * ({@link ActionVerdict#ofSiteRefusal}). The default returns {@code null}.
     *
     * @param refusal the verdict of the refused site
     * @return the short line without a final period, or {@code null} to use the HUD's own text
     */
    default @Nullable String findSiteRefusalText(@NotNull ActionVerdict refusal) {
        return null;
    }
}

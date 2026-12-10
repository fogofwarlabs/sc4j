package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names content in the player's language: unit types, resource and capacity kinds, techs, upgrades and the refusals of the game's own placement
 * rules.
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
     * Finds the shown text of a placement refusal, such as one the game defines ({@link PlacementVerdict#ofRefusal}). The default returns
     * {@code null}.
     *
     * @param refusal the verdict of the placement rules for the site
     * @return the short line without a final period, or {@code null} to use the HUD's own text
     */
    default @Nullable String findSiteRefusalText(@NotNull PlacementVerdict refusal) {
        return null;
    }
}

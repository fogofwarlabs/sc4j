package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names content for the player: the shown name of a unit type, a resource or capacity kind, a tech or an upgrade, in the player's language. The
 * HUD shows these names in its texts and fills them into the engine texts that name content (for example a refusal's missing resource). A game
 * also names the refusals of its own placement rules ({@link #findSiteRefusalText}).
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
     * Finds the shown text of a site the game's placement rules refuse, in the player's language, for example the text of a refusal the game
     * defines ({@link PlacementVerdict#ofRefusal}) by its name ({@link PlacementVerdict#getName()}). The default has none.
     *
     * @param refusal the verdict of the placement rules for the site
     * @return the short line without a final period, or {@code null} for the HUD's own text of a site that does not take the building
     */
    default @Nullable String findSiteRefusalText(@NotNull PlacementVerdict refusal) {
        return null;
    }
}

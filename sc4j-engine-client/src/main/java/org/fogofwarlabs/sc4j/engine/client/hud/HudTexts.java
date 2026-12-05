package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.rules.requirement.MissingUnitResult;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Holds the engine HUD texts ({@link HudText}) of one locale, read from the HUD catalog once when it is created, so reading a text allocates
 * nothing. The locale is the run's ({@code ModContext.getLocale()}); a game screen creates the texts of its locale and hands them to its HUD
 * widgets. A language the catalog does not have reads the English texts.
 */
public final class HudTexts {
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.engine.client.hud.hud",
                                                                        HudTexts.class.getClassLoader());

    private final @NotNull Locale locale;
    private final @NotNull String @NotNull [] texts;

    /**
     * Creates a {@link HudTexts} instance with the texts of a locale.
     *
     * @param locale the locale of the texts
     * @throws MissingResourceException if the catalog lacks a text
     */
    public HudTexts(@NotNull Locale locale) {
        HudText[] keys = HudText.values();

        this.locale = locale;
        this.texts  = new String[keys.length];

        for (HudText key : keys) {
            this.texts[key.ordinal()] = CATALOG.get(key, locale);
        }
    }

    /**
     * @return the locale of the texts
     */
    public @NotNull Locale getLocale() {
        return this.locale;
    }


    /**
     * Returns a text.
     *
     * @param text the text's key
     * @return the text of the locale's language, the English text for a language the catalog does not have
     */
    public @NotNull String get(@NotNull HudText text) {
        return this.texts[text.ordinal()];
    }

    /**
     * Returns a text with its values.
     *
     * @param text   the text's key
     * @param values the values of the text's {@code {0}}, {@code {1}}, ... placeholders in order
     * @return the formatted text
     */
    public @NotNull String format(@NotNull HudText text, @NotNull Object @NotNull ... values) {
        return Exceptions.format(this.get(text), values);
    }

    /**
     * Describes a refused verdict of the game's rules in a short line without a final period, for example {@code Not enough Gold} or
     * {@code Needs Barracks}: a missing completed unit names its type, a missing resource or capacity its kind; a site the game names the refusal
     * of ({@link ContentNames#findSiteRefusalText}) its text; a full queue, a busy unit and a site that does not take the building have their own
     * texts; every other refusal is not available yet.
     *
     * @param verdict the refused verdict
     * @param names   the shown names of the content and of the game's site refusals
     * @return the line
     */
    public @NotNull String describe(@NotNull ActionVerdict verdict, @NotNull ContentNames names) {
        ResourceKind resourceKind = verdict.getResourceKind();
        CapacityKind capacityKind = verdict.getCapacityKind();
        PlacementVerdict placement = verdict.getPlacement();

        if (verdict.getRequirement() instanceof MissingUnitResult missing) {
            return this.format(HudText.REFUSAL_NEEDS, names.getName(missing.getUnitType()));
        }

        if (resourceKind != null) {
            return this.format(HudText.REFUSAL_NOT_ENOUGH, names.getName(resourceKind));
        }

        if (capacityKind != null) {
            return this.format(HudText.REFUSAL_NOT_ENOUGH, names.getName(capacityKind));
        }

        String siteRefusal = placement != null ? names.findSiteRefusalText(placement) : null;

        if (siteRefusal != null) {
            return siteRefusal;
        }

        HudText text = switch (verdict.getReason()) {
            case QUEUE_FULL -> HudText.REFUSAL_QUEUE_FULL;
            case BUSY -> HudText.REFUSAL_BUSY;
            case INVALID_SITE -> HudText.REFUSAL_INVALID_SITE;
            default -> HudText.REFUSAL_NOT_AVAILABLE;
        };

        return this.get(text);
    }
}

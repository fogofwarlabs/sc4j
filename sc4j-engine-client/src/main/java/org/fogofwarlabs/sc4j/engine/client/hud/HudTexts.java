package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TextTable;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.rules.requirement.MissingUnitResult;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Holds the engine HUD texts ({@link HudText}) of one locale, read from the HUD catalog ({@link TextTable}). The locale may change
 * ({@link #setLocale}); the parts that hold the texts read the new locale's texts from then on. A language the catalog does not have reads the
 * English texts.
 */
public final class HudTexts {
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.engine.client.hud.hud",
                                                                        HudTexts.class.getClassLoader());

    private @NotNull Locale locale;
    private final @NotNull TextTable<HudText> table;

    /**
     * Creates a {@link HudTexts} instance with the texts of a locale.
     *
     * @param locale the locale of the texts
     * @throws MissingResourceException if the catalog lacks a text
     */
    public HudTexts(@NotNull Locale locale) {
        this.locale = locale;
        this.table  = new TextTable<>(CATALOG, HudText.class, () -> this.locale);
    }

    /**
     * @return the locale of the texts
     */
    public @NotNull Locale getLocale() {
        return this.locale;
    }

    /**
     * Sets the locale of the texts; the next read of a text reads them from the catalog. A locale equal to the current one changes nothing.
     *
     * @param locale the locale of the texts
     */
    public void setLocale(@NotNull Locale locale) {
        if (locale.equals(this.locale)) {
            return;
        }

        this.locale = locale;
    }


    /**
     * Returns a text.
     *
     * @param text the text's key
     * @return the text of the locale's language, the English text for a language the catalog does not have
     * @throws MissingResourceException if the catalog lacks a text of a changed locale
     */
    public @NotNull String get(@NotNull HudText text) {
        return this.table.get(text);
    }

    /**
     * Returns a text with its values.
     *
     * @param text   the text's key
     * @param values the values of the text's {@code {0}}, {@code {1}}, ... placeholders in order
     * @return the formatted text
     * @throws MissingResourceException if the catalog lacks a text of a changed locale
     */
    public @NotNull String format(@NotNull HudText text, @NotNull Object @NotNull ... values) {
        return this.table.format(text, values);
    }

    /**
     * Describes a refused verdict of the game's rules in a short line without a final period, for example {@code Not enough Gold}.
     * <p>
     * A missing completed unit names its type, a missing resource or capacity its kind and a site refusal the game names
     * ({@link ContentNames#findSiteRefusalText}) its text. A full queue, a busy unit, an invalid site, a container without room, missing energy
     * and a running cooldown have their own texts; every other refusal reads as not available.
     *
     * @param verdict the refused verdict
     * @param names   the shown names of the content and of the game's site refusals
     * @return the line
     */
    public @NotNull String describe(@NotNull ActionVerdict verdict, @NotNull ContentNames names) {
        ResourceKind resourceKind = verdict.findResourceKind();
        CapacityKind capacityKind = verdict.findCapacityKind();

        if (verdict.findRequirement() instanceof MissingUnitResult missing) {
            return this.format(HudText.REFUSAL_NEEDS, names.getName(missing.getUnitType()));
        }

        if (resourceKind != null) {
            return this.format(HudText.REFUSAL_NOT_ENOUGH, names.getName(resourceKind));
        }

        if (capacityKind != null) {
            return this.format(HudText.REFUSAL_NOT_ENOUGH, names.getName(capacityKind));
        }

        String siteRefusal = verdict.getReason() == ActionVerdict.Reason.INVALID_SITE ? names.findSiteRefusalText(verdict) : null;

        if (siteRefusal != null) {
            return siteRefusal;
        }

        HudText text = switch (verdict.getReason()) {
            case QUEUE_FULL -> HudText.REFUSAL_QUEUE_FULL;
            case BUSY -> HudText.REFUSAL_BUSY;
            case INVALID_SITE -> HudText.REFUSAL_INVALID_SITE;
            case NO_ROOM -> HudText.REFUSAL_NO_ROOM;
            case NOT_ENOUGH_ENERGY -> HudText.REFUSAL_NOT_ENOUGH_ENERGY;
            case COOLING_DOWN -> HudText.REFUSAL_COOLING_DOWN;
            default -> HudText.REFUSAL_NOT_AVAILABLE;
        };

        return this.get(text);
    }
}

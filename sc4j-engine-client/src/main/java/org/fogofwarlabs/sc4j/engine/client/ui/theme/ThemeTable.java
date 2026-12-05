package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Chooses the {@link Theme} of a player by the player's faction: the faction's theme when the table has one, else the default theme, which
 * also serves a player without faction and an observer.
 */
public final class ThemeTable {
    private final @NotNull Theme defaultTheme;
    private final @NotNull Map<@NotNull Faction, @NotNull Theme> factionThemes;

    /**
     * Creates a {@link ThemeTable} instance without faction themes.
     *
     * @param defaultTheme the theme of a faction without its own theme, of a player without faction and of an observer
     */
    public ThemeTable(@NotNull Theme defaultTheme) {
        this.defaultTheme  = defaultTheme;
        this.factionThemes = new HashMap<>();
    }

    /**
     * @return the theme of a faction without its own theme, of a player without faction and of an observer
     */
    public @NotNull Theme getDefaultTheme() {
        return this.defaultTheme;
    }

    /**
     * Sets the theme of a faction.
     *
     * @param faction the faction
     * @param theme   the theme of the faction's players
     */
    public void setFactionTheme(@NotNull Faction faction, @NotNull Theme theme) {
        this.factionThemes.put(faction, theme);
    }


    /**
     * Finds the theme of a faction.
     *
     * @param faction the faction, or {@code null} for a player without faction or an observer
     * @return the faction's theme, or the default theme if the table has none for the faction
     */
    public @NotNull Theme findTheme(@Nullable Faction faction) {
        return faction != null ? this.factionThemes.getOrDefault(faction, this.defaultTheme) : this.defaultTheme;
    }
}

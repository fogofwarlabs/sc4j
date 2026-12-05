package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.*;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the style keys of the engine HUD widgets with the engine's plain default look: translucent black panels on a translucent black
 * console plate, a grey minimap border, team colour squares as slots, flat buttons, and tooltips and dialogs with a light outline. A game's
 * HUD theme sets these keys (per faction through a {@link org.fogofwarlabs.sc4j.engine.client.ui.theme.ThemeTable}).
 */
public final class HudStyles {
    private static final int PANEL_COLOR = 0x000000A0;
    private static final int BUTTON_COLOR = 0x303848FF;
    private static final int PENDING_BUTTON_COLOR = 0x607030FF;
    private static final int OUTLINE_COLOR = 0x8090A0FF;
    private static final int MINIMAP_BORDER_COLOR = 0x808080FF;
    private static final int TOOLTIP_COLOR = 0x000000D0;
    private static final float OUTLINE_THICKNESS = 1;

    private static final @NotNull BoxStyle BUTTON_BOX = new ColorBoxStyle(BUTTON_COLOR, OUTLINE_COLOR, OUTLINE_THICKNESS);
    private static final @NotNull BoxStyle OUTLINED_BOX = new ColorBoxStyle(TOOLTIP_COLOR, OUTLINE_COLOR, OUTLINE_THICKNESS);

    /**
     * The box of the resource bar.
     */
    public static final @NotNull StyleKey<BoxStyle> RESOURCE_BAR = StyleKey.of("hud-resource-bar", new ColorBoxStyle(PANEL_COLOR));
    /**
     * The plate of the bottom console: the box over the console's whole rectangle, drawn behind its panels and seen between them.
     */
    public static final @NotNull StyleKey<BoxStyle> CONSOLE = StyleKey.of("hud-console", new ColorBoxStyle(PANEL_COLOR));
    /**
     * The box drawn under the minimap's terrain, seen where the map does not cover the panel (the corners of an isometric map).
     */
    public static final @NotNull StyleKey<BoxStyle> MINIMAP_BACKGROUND = StyleKey.of("hud-minimap-background", ColorBoxStyle.NONE);
    /**
     * The box drawn over the minimap, its border.
     */
    public static final @NotNull StyleKey<BoxStyle> MINIMAP_BORDER = StyleKey.of("hud-minimap-border",
                                                                                 new ColorBoxStyle(0, MINIMAP_BORDER_COLOR, OUTLINE_THICKNESS));
    /**
     * The colours of the minimap's units, fog and camera outline and the size of its pings.
     */
    public static final @NotNull StyleKey<MinimapStyle> MINIMAP = StyleKey.of("hud-minimap", new StandardMinimapStyle());
    /**
     * The box of the selection panel.
     */
    public static final @NotNull StyleKey<BoxStyle> SELECTION_PANEL = StyleKey.of("hud-selection-panel", new ColorBoxStyle(PANEL_COLOR));
    /**
     * The slot of a selected unit, drawn under its portrait, or none for a team colour square.
     */
    public static final @NotNull StyleKey<BoxStyle> SELECTION_SLOT = StyleKey.of("hud-selection-slot", null);
    /**
     * The side of a selected unit's square slot in logical units.
     */
    public static final @NotNull StyleKey<Float> SLOT_SIZE = StyleKey.of("hud-slot-size", 32f);
    /**
     * The box of the command card.
     */
    public static final @NotNull StyleKey<BoxStyle> COMMAND_CARD = StyleKey.of("hud-command-card", new ColorBoxStyle(PANEL_COLOR));
    /**
     * The box of the console's region for a queue panel, drawn under the panel.
     */
    public static final @NotNull StyleKey<BoxStyle> QUEUE_PANEL = StyleKey.of("hud-queue-panel", new ColorBoxStyle(PANEL_COLOR));
    /**
     * The boxes of the HUD buttons (command card, queue slots, replay and dialog buttons); a button whose targeted action waits is drawn
     * pressed.
     */
    public static final @NotNull StyleKey<ButtonStyle> BUTTON = StyleKey.of(
            "hud-button",
            new ButtonStyle(BUTTON_BOX, BUTTON_BOX, new ColorBoxStyle(PENDING_BUTTON_COLOR, OUTLINE_COLOR, OUTLINE_THICKNESS), BUTTON_BOX)
    );
    /**
     * The box of a tooltip.
     */
    public static final @NotNull StyleKey<BoxStyle> TOOLTIP = StyleKey.of("hud-tooltip", OUTLINED_BOX);
    /**
     * The padding between a tooltip's box and its text in logical units, at least the box's border.
     */
    public static final @NotNull StyleKey<Float> TOOLTIP_PADDING = StyleKey.of("hud-tooltip-padding", 4f);
    /**
     * The box of a HUD dialog, for example the network waiting dialog.
     */
    public static final @NotNull StyleKey<BoxStyle> DIALOG = StyleKey.of("hud-dialog", OUTLINED_BOX);
    /**
     * The padding between a HUD dialog's box and its content in logical units, at least the box's border.
     */
    public static final @NotNull StyleKey<Float> DIALOG_PADDING = StyleKey.of("hud-dialog-padding", 8f);
    /**
     * The catalog of the HUD's content pictures (unit and order icons, portraits, resource and capacity icons, {@link HudIcons}), kept apart
     * from the styles; a widget shows text where it has no icon.
     */
    public static final @NotNull StyleKey<IconCatalog> ICONS = StyleKey.of("hud-icons", IconCatalog.createEmpty());
    /**
     * The look of the hit point, damage layer and progress bars.
     */
    public static final @NotNull StyleKey<StatusBar> STATUS_BAR = StyleKey.of("hud-status-bar", StatusBar.DEFAULT);
    /**
     * The colour of HUD texts.
     */
    public static final @NotNull StyleKey<Integer> TEXT_COLOR = StyleKey.of("hud-text-color", 0xFFFFFFFF);
    /**
     * The colour of costs in tooltips.
     */
    public static final @NotNull StyleKey<Integer> COST_COLOR = StyleKey.of("hud-cost-color", 0xE8D8A0FF);
    /**
     * The colour of the reason a command is refused, in tooltips.
     */
    public static final @NotNull StyleKey<Integer> REFUSAL_COLOR = StyleKey.of("hud-refusal-color", 0xFF7060FF);
    /**
     * The colour of what a command's result will wait for, in tooltips.
     */
    public static final @NotNull StyleKey<Integer> WARNING_COLOR = StyleKey.of("hud-warning-color", 0xFFC040FF);
    /**
     * The colour of stats and statuses: a selected unit's armour, damage and progress texts, counts and the replay's speed.
     */
    public static final @NotNull StyleKey<Integer> STAT_COLOR = StyleKey.of("hud-stat-color", 0xC8D2DCFF);
    /**
     * The colour of what a selected unit does: its order and what it carries.
     */
    public static final @NotNull StyleKey<Integer> ACTIVITY_COLOR = StyleKey.of("hud-activity-color", 0xF0DC96FF);
    /**
     * The colour of names in HUD dialogs, for example the waited participants.
     */
    public static final @NotNull StyleKey<Integer> NAME_COLOR = StyleKey.of("hud-name-color", 0xE8D8A0FF);
    /**
     * The fill of progress bars: construction, research, production and replay.
     */
    public static final @NotNull StyleKey<Integer> PROGRESS_COLOR = StyleKey.of("hud-progress-color", 0xE0B040FF);
    /**
     * The empty part of a production progress bar while its entry waits.
     */
    public static final @NotNull StyleKey<Integer> WAITING_BAR_COLOR = StyleKey.of("hud-waiting-bar-color", 0x802018FF);
    /**
     * The colour of the message lines over the world.
     */
    public static final @NotNull StyleKey<Integer> MESSAGE_COLOR = StyleKey.of("hud-message-color", 0xF0E6C8FF);
    /**
     * The colour of the status line over the world, for example the game time and the speed.
     */
    public static final @NotNull StyleKey<Integer> STATUS_COLOR = StyleKey.of("hud-status-color", 0xC8D2DCFF);
    /**
     * The width of the console's region for a queue panel in logical units, at most half the room between the minimap and the command card.
     */
    public static final @NotNull StyleKey<Float> QUEUE_PANEL_WIDTH = StyleKey.of("hud-queue-panel-width", 268f);

    private HudStyles() {
    }
}

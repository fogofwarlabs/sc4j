package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one button of a {@link CommandCard}: its label, the description its tooltip shows, if any, its {@link Hotkey}, the {@link CommandAction} it
 * runs, how it finds its icon in the theme's icon catalog ({@link HudStyles#ICONS}), the grid cell it names, if any, and whether it is enabled. A
 * disabled button shows unavailable and neither its press nor its hotkey runs it.
 */
public final class CommandButton {
    /**
     * The column and row of a button without a cell of its own: it takes the next free cell.
     */
    public static final int NO_CELL = -1;

    /**
     * Finds the icon of a button in an icon catalog.
     */
    @FunctionalInterface
    public interface IconLookup {
        /**
         * Finds the icon.
         *
         * @param icons the icon catalog of the theme
         * @return the icon, or {@code null} if the catalog has none
         */
        @Nullable Icon find(@NotNull IconCatalog icons);
    }

    /**
     * Builds {@link CommandButton} instances.
     */
    public static final class Builder {
        private final @NotNull String label;
        private final @NotNull CommandAction action;

        private @Nullable StyledText description;
        private @Nullable Hotkey hotkey;
        private @Nullable IconLookup icon;

        private int column;
        private int row;

        private boolean enabled;

        private Builder(@NotNull String label, @NotNull CommandAction action) {
            this.label  = label;
            this.action = action;

            this.description = null;
            this.hotkey      = null;
            this.icon        = null;

            this.column = NO_CELL;
            this.row    = NO_CELL;

            this.enabled = true;
        }

        /**
         * Sets the description of the button, which its tooltip shows under the label and the cost.
         *
         * @param description the line, whose text outside the spans shows in the theme's {@link HudStyles#STAT_COLOR}, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setDescription(@Nullable StyledText description) {
            this.description = description;

            return this;
        }

        /**
         * Sets the hotkey of the button.
         *
         * @param hotkey the hotkey, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setHotkey(@Nullable Hotkey hotkey) {
            this.hotkey = hotkey;

            return this;
        }

        /**
         * Sets how the button finds its icon.
         *
         * @param icon the lookup of the button's icon, or {@code null} for a button that shows its label
         * @return this instance for chaining
         */
        public @NotNull Builder setIcon(@Nullable IconLookup icon) {
            this.icon = icon;

            return this;
        }

        /**
         * Sets the cell of the card's grid the button shows in.
         *
         * @param column the column from {@code 0}
         * @param row    the row from {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the column or the row is negative
         */
        public @NotNull Builder setCell(int column, int row) {
            if (column < 0 || row < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid command button cell {0}, {1}", column, row);
            }

            this.column = column;
            this.row    = row;

            return this;
        }

        /**
         * Sets whether the button is enabled; a disabled button shows unavailable and does not run.
         *
         * @param enabled whether the button runs its action
         * @return this instance for chaining
         */
        public @NotNull Builder setEnabled(boolean enabled) {
            this.enabled = enabled;

            return this;
        }

        /**
         * Builds a {@link CommandButton} instance from the builder's values.
         *
         * @return the built {@link CommandButton} instance
         */
        public @NotNull CommandButton build() {
            return new CommandButton(this);
        }
    }

    /**
     * Creates a {@link Builder} instance of an enabled button without description, hotkey, icon and cell.
     *
     * @param label  the shown label
     * @param action the action the button runs
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder(@NotNull String label, @NotNull CommandAction action) {
        return new Builder(label, action);
    }


    private final @NotNull String label;
    private final @NotNull CommandAction action;

    private final @Nullable StyledText description;
    private final @Nullable Hotkey hotkey;
    private final @Nullable IconLookup icon;

    private final int column;
    private final int row;

    private final boolean enabled;

    /**
     * Creates an enabled {@link CommandButton} instance without description, icon and cell.
     *
     * @param label  the shown label
     * @param hotkey the key that presses the button without modifiers, or {@code null} for none
     * @param action the action the button runs
     * @throws IllegalArgumentException if the hotkey is {@link Key#UNKNOWN}
     */
    public CommandButton(@NotNull String label, @Nullable Key hotkey, @NotNull CommandAction action) {
        this(label, hotkey, action, null);
    }

    /**
     * Creates an enabled {@link CommandButton} instance without description and cell.
     *
     * @param label  the shown label
     * @param hotkey the key that presses the button without modifiers, or {@code null} for none
     * @param action the action the button runs
     * @param icon   the lookup of the button's icon, or {@code null} for a button that shows its label
     * @throws IllegalArgumentException if the hotkey is {@link Key#UNKNOWN}
     */
    public CommandButton(@NotNull String label, @Nullable Key hotkey, @NotNull CommandAction action, @Nullable IconLookup icon) {
        this(builder(label, action).setHotkey(hotkey != null ? Hotkey.of(hotkey) : null).setIcon(icon));
    }

    private CommandButton(@NotNull Builder builder) {
        this.label  = builder.label;
        this.action = builder.action;

        this.description = builder.description;
        this.hotkey      = builder.hotkey;
        this.icon        = builder.icon;

        this.column = builder.column;
        this.row    = builder.row;

        this.enabled = builder.enabled;
    }

    /**
     * @return the shown label
     */
    public @NotNull String getLabel() {
        return this.label;
    }

    /**
     * @return the line the button's tooltip shows under the label and the cost, or {@code null} for none
     */
    public @Nullable StyledText getDescription() {
        return this.description;
    }

    /**
     * @return the hotkey that presses the button, or {@code null} for none
     */
    public @Nullable Hotkey getHotkey() {
        return this.hotkey;
    }

    /**
     * @return the action the button runs
     */
    public @NotNull CommandAction getAction() {
        return this.action;
    }

    /**
     * @return the column of the cell the button shows in, or {@link #NO_CELL} for a button that takes the next free cell
     */
    public int getColumn() {
        return this.column;
    }

    /**
     * @return the row of the cell the button shows in, or {@link #NO_CELL} for a button that takes the next free cell
     */
    public int getRow() {
        return this.row;
    }

    /**
     * @return {@code true} if the button names the cell it shows in, {@code false} otherwise
     */
    public boolean hasCell() {
        return this.column != NO_CELL;
    }

    /**
     * @return {@code true} if the button runs its action, {@code false} otherwise
     */
    public boolean isEnabled() {
        return this.enabled;
    }


    /**
     * Finds the button's icon in an icon catalog.
     *
     * @param icons the icon catalog of the theme
     * @return the icon, or {@code null} if the button has no icon lookup or the catalog has none
     */
    public @Nullable Icon findIcon(@NotNull IconCatalog icons) {
        IconLookup lookup = this.icon;

        return lookup != null ? lookup.find(icons) : null;
    }
}

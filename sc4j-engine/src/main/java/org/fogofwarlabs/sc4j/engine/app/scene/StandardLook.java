package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.text.ChainFont;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.resource.text.AwtOutlineFont;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * Holds how the engine's default scenes look without pictures of a mod: the default {@link ClientLook}. Its font is a {@link ChainFont} of the
 * JDK's logical {@value #FONT_NAME} font ({@link AwtOutlineFont}) at {@value #FONT_SIZE} pixels per em, which falls back to the system's fonts
 * for characters its first font lacks and makes each glyph when first drawn, drawn pixel snapped by default ({@link TextStyle#isPixelSnapped});
 * the menus are drawn in the toolkit's plain colours, the world without pictures ({@link StandardGameWorld}) and the scenes play no sound and no
 * music. A {@link Builder} sets the shown names of the content, the hotkeys of the command card and the team colours; each one not set is the
 * {@link ClientLook} default.
 */
public class StandardLook implements ClientLook {
    /**
     * The JDK logical font of the look.
     */
    public static final @NotNull String FONT_NAME = "Dialog";
    /**
     * The em size of the font in pixels.
     */
    public static final int FONT_SIZE = 14;

    /**
     * Builds {@link StandardLook} instances.
     */
    public static final class Builder {
        private @Nullable ContentNames names;
        private @Nullable Supplier<@NotNull CommandHotkeys> hotkeys;
        private @Nullable List<@NotNull Integer> teamColors;

        /**
         * Creates a {@link Builder} instance of a look with the {@link ClientLook} default names, hotkeys and team colours.
         */
        public Builder() {
            this.names      = null;
            this.hotkeys    = null;
            this.teamColors = null;
        }

        /**
         * Sets the shown names of the content.
         *
         * @param names the shown names
         * @return this instance for chaining
         */
        public @NotNull Builder setNames(@NotNull ContentNames names) {
            this.names = names;

            return this;
        }

        /**
         * Sets how the hotkeys of the default command card are created.
         *
         * @param hotkeys creates the hotkeys of one command card
         * @return this instance for chaining
         */
        public @NotNull Builder setHotkeys(@NotNull Supplier<@NotNull CommandHotkeys> hotkeys) {
            this.hotkeys = hotkeys;

            return this;
        }

        /**
         * Sets the team colours of the players by colour index.
         *
         * @param teamColors the colours, packed {@code 0xRRGGBB}, copied
         * @return this instance for chaining
         * @throws IllegalArgumentException if no colour is given
         */
        public @NotNull Builder setTeamColors(@NotNull List<@NotNull Integer> teamColors) {
            if (teamColors.isEmpty()) {
                throw Exceptions.newIllegalArgumentException("A look needs at least one team colour.");
            }

            this.teamColors = List.copyOf(teamColors);

            return this;
        }

        /**
         * Builds a {@link StandardLook} instance from the builder's values.
         *
         * @return the built {@link StandardLook} instance
         */
        public @NotNull StandardLook build() {
            return new StandardLook(this);
        }
    }


    private final @NotNull AwtOutlineFont outlineFont;
    private final @NotNull ChainFont font;

    private final @Nullable ContentNames names;
    private final @Nullable Supplier<@NotNull CommandHotkeys> hotkeys;
    private final @Nullable List<@NotNull Integer> teamColors;

    /**
     * Creates a {@link StandardLook} instance with the {@link ClientLook} default names, hotkeys and team colours.
     */
    public StandardLook() {
        this(new Builder());
    }

    /**
     * Creates a {@link StandardLook} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardLook(@NotNull Builder builder) {
        this.outlineFont = new AwtOutlineFont(new java.awt.Font(FONT_NAME, java.awt.Font.PLAIN, FONT_SIZE));
        this.font        = new ChainFont.Builder().addSource(this.outlineFont, FONT_SIZE)
                                                  .setDefaultStyle(new TextStyle.Builder().setPixelSnapped(true).build())
                                                  .build();

        this.names      = builder.names;
        this.hotkeys    = builder.hotkeys;
        this.teamColors = builder.teamColors;
    }

    /**
     * @return the font of the menus and the HUD texts
     */
    @Override
    public @NotNull Font getFont() {
        return this.font;
    }

    /**
     * Returns the shown names of the content: the names the builder set, or the {@link ClientLook} default.
     *
     * @return the shown names
     */
    @Override
    public @NotNull ContentNames getNames() {
        return this.names != null ? this.names : ClientLook.super.getNames();
    }

    /**
     * Returns the team colours of the players by colour index: the colours the builder set, or the {@link ClientLook} default.
     *
     * @return the colours, packed {@code 0xRRGGBB}
     */
    @Override
    public @NotNull List<@NotNull Integer> getTeamColors() {
        return this.teamColors != null ? this.teamColors : ClientLook.super.getTeamColors();
    }


    /**
     * Creates the hotkeys of the default command card: those of the builder's supplier, or the {@link ClientLook} default.
     *
     * @return the created {@link CommandHotkeys} instance
     */
    @Override
    public @NotNull CommandHotkeys createHotkeys() {
        return this.hotkeys != null ? this.hotkeys.get() : ClientLook.super.createHotkeys();
    }

    /**
     * Disposes resources: releases the font and the pictures of the look.
     */
    @Override
    public void close() {
        this.font.close();
        this.outlineFont.close();
    }
}

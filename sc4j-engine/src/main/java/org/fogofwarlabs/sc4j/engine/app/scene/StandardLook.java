package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.hud.HudText;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextColorHook;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.jetbrains.annotations.NotNull;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Holds how the engine's default scenes look without pictures of a mod: the default {@link ClientLook}. Its font is the JDK's logical
 * {@value #FONT_NAME} font rasterized at {@value #FONT_SIZE} pixels for the printable ASCII and Latin-1 characters and every character of the
 * engine's texts in the run's locale; the menus are drawn in the toolkit's plain colours, the world without pictures ({@link StandardGameWorld})
 * and the scenes play no sound.
 */
public final class StandardLook implements ClientLook {
    /**
     * The JDK logical font the look rasterizes.
     */
    public static final @NotNull String FONT_NAME = "Dialog";
    /**
     * The size of the rasterized font in pixels.
     */
    public static final int FONT_SIZE = 14;

    private static final int FIRST_ASCII = 0x20;
    private static final int LAST_ASCII = 0x7E;
    private static final int FIRST_LATIN = 0xA0;
    private static final int LAST_LATIN = 0xFF;

    private static final int SHEET_COLUMNS = 32;
    private static final int CELL_MARGIN = 2;

    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int ALPHA_SHIFT = 24;

    /**
     * Rasterizes the default font face for the texts of a locale.
     *
     * @param locale the locale of the shown texts
     * @return the created {@link FontFace} instance
     */
    public static @NotNull FontFace createFontFace(@NotNull Locale locale) {
        java.awt.Font font = new java.awt.Font(FONT_NAME, java.awt.Font.PLAIN, FONT_SIZE);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D probeGraphics = probe.createGraphics();
        FontMetrics metrics = probeGraphics.getFontMetrics(font);
        List<Integer> characters = collectCharacters(locale, font);
        int lineHeight = metrics.getAscent() + metrics.getDescent();
        int cellWidth = metrics.getMaxAdvance() + CELL_MARGIN;
        int rows = (characters.size() + SHEET_COLUMNS - 1) / SHEET_COLUMNS;
        BufferedImage sheet = new BufferedImage(cellWidth * SHEET_COLUMNS, lineHeight * Math.max(rows, 1), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = sheet.createGraphics();
        List<FontGlyph> glyphs = new ArrayList<>(characters.size());

        probeGraphics.dispose();

        graphics.setFont(font);
        graphics.setColor(new Color(TEXT_COLOR, true));
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        for (int index = 0; index < characters.size(); index++) {
            int cellX = index % SHEET_COLUMNS * cellWidth;
            int cellY = index / SHEET_COLUMNS * lineHeight;

            graphics.drawString(Character.toString(characters.get(index)), cellX, cellY + metrics.getAscent());
        }

        graphics.dispose();

        int[] colors = sheet.getRGB(0, 0, sheet.getWidth(), sheet.getHeight(), null, 0, sheet.getWidth());
        byte[] coverage = new byte[colors.length];

        for (int index = 0; index < colors.length; index++) {
            coverage[index] = (byte) (colors[index] >>> ALPHA_SHIFT);
        }

        for (int index = 0; index < characters.size(); index++) {
            int codePoint = characters.get(index);

            glyphs.add(createGlyph(colors, sheet.getWidth(), codePoint, index % SHEET_COLUMNS * cellWidth, index / SHEET_COLUMNS * lineHeight,
                                   cellWidth, lineHeight, metrics.charWidth(codePoint)));
        }

        return new FontFace(lineHeight, sheet.getWidth(), PixelLayer.ofAlpha(coverage), glyphs);
    }

    private static @NotNull List<@NotNull Integer> collectCharacters(@NotNull Locale locale, java.awt.@NotNull Font font) {
        TreeSet<Integer> characters = new TreeSet<>();
        AppTexts appTexts = new AppTexts(locale);
        HudTexts hudTexts = new HudTexts(locale);

        for (int character = FIRST_ASCII; character <= LAST_ASCII; character++) {
            characters.add(character);
        }

        for (int character = FIRST_LATIN; character <= LAST_LATIN; character++) {
            characters.add(character);
        }

        for (AppText text : AppText.values()) {
            appTexts.get(text).codePoints().forEach(characters::add);
        }

        for (HudText text : HudText.values()) {
            hudTexts.get(text).codePoints().forEach(characters::add);
        }

        characters.removeIf(character -> Character.isISOControl(character) || !font.canDisplay(character));

        return new ArrayList<>(characters);
    }

    private static @NotNull FontGlyph createGlyph(int @NotNull [] colors, int sheetWidth, int codePoint, int cellX, int cellY,
                                                  int cellWidth, int cellHeight, int advance) {
        int left = cellWidth;
        int top = cellHeight;
        int right = -1;
        int bottom = -1;

        for (int y = 0; y < cellHeight; y++) {
            for (int x = 0; x < cellWidth; x++) {
                if (colors[(cellY + y) * sheetWidth + cellX + x] >>> ALPHA_SHIFT != 0) {
                    left   = Math.min(left, x);
                    top    = Math.min(top, y);
                    right  = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }

        if (right < 0) {
            return new FontGlyph(codePoint, advance, 0, 0, 0, 0, cellX, cellY);
        }

        return new FontGlyph(codePoint, advance, left, top, right - left + 1, bottom - top + 1, cellX + left, cellY + top);
    }


    private final @NotNull BitmapFont font;

    /**
     * Creates a {@link StandardLook} instance: rasterizes its font for the texts of a locale and uploads it to the canvas.
     *
     * @param canvas the canvas the scenes draw on
     * @param locale the run's locale
     */
    public StandardLook(@NotNull Canvas canvas, @NotNull Locale locale) {
        this.font = new BitmapFont(canvas, createFontFace(locale), TextColorHook.NONE);
    }

    /**
     * @return the font of the menus and the HUD texts
     */
    @Override
    public @NotNull Font getFont() {
        return this.font;
    }

    /**
     * Disposes resources: releases the font and the pictures of the look.
     */
    @Override
    public void close() {
        this.font.close();
    }
}
